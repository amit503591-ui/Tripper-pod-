package com.example.data.ble

import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.ManeuverType
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDisplayState
import java.util.UUID

/**
 * Royal Enfield Tripper Pod (`RE_DISP`) re-engineered BLE protocol implementation.
 *
 * Cross-validated framing constants:
 *  - Primary Service UUID: `01ff0100-ba5e-f4ee-5ca1-eb1e5e4b1ce0` (prefix `01ff0100-`)
 *  - Bidirectional Char UUID (Write + Notify): `01ff0101-ba5e-f4ee-5ca1-eb1e5e4b1ce0` (prefix `01ff0101-`)
 *  - Fixed 20-byte frames: 18-byte zero-padded payload + 2-byte CRC-16/CCITT-FALSE (big-endian)
 *  - Commands:
 *      - `0x21 0x01`: Show 6-digit pairing PIN on Pod (`PKT_PIN_SHOW`)
 *      - `0x21 0x00`: Close / resume session for known device (`PKT_CLOSE`)
 *      - `0x20` + digits: Submit 6-digit pairing PIN
 *      - `0x50`: Set time
 *      - `0x03` (×2): Ping firmware version
 *      - `0x10 0x11`: Primary navigation frame (Pod ACKs with `0x10`)
 *
 * Note: Sub-field byte offsets for `0x50` (set time) and `0x10 0x11` (navigation) use
 * clean isolated encoders so they can be refined directly once `reference-packets.json`,
 * `navigation.md`, and `maneuvers.md` are supplied.
 */
object TripperReDispProtocol {

    val SERVICE_UUID: UUID = UUID.fromString("01ff0100-ba5e-f4ee-5ca1-eb1e5e4b1ce0")
    val CHARACTERISTIC_UUID: UUID = UUID.fromString("01ff0101-ba5e-f4ee-5ca1-eb1e5e4b1ce0")

    private const val SERVICE_PREFIX = "01ff0100-"
    private const val CHAR_PREFIX = "01ff0101-"

    const val FRAME_LENGTH = 20
    const val PAYLOAD_LENGTH = 18
    const val KEEPALIVE_INTERVAL_MS = 1_000L

    // Verified command opcodes
    const val CMD_PING_FIRMWARE = 0x03
    const val CMD_NAV = 0x10
    const val SUBCMD_NAV_UPDATE = 0x11
    const val CMD_PIN_SUBMIT = 0x20
    const val CMD_PAIRING_CTRL = 0x21
    const val SUBCMD_CLOSE_RESUME = 0x00
    const val SUBCMD_PIN_SHOW = 0x01
    const val CMD_SET_TIME = 0x50

    sealed class PodResponse {
        abstract val rawHex: String

        data class NavAck(override val rawHex: String, val statusByte: Int) : PodResponse()
        data class FirmwareInfo(override val rawHex: String, val versionHint: String) : PodResponse()
        data class PairingEvent(override val rawHex: String, val opcode: Int, val statusByte: Int) : PodResponse()
        data class Unknown(override val rawHex: String, val opcode: Int) : PodResponse()
    }

    fun isReDispServiceUuid(uuid: UUID): Boolean =
        uuid == SERVICE_UUID || uuid.toString().lowercase().startsWith(SERVICE_PREFIX)

    fun isReDispServiceUuid(raw: String): Boolean =
        raw.trim().lowercase().startsWith(SERVICE_PREFIX)

    fun isReDispCharUuid(uuid: UUID): Boolean =
        uuid == CHARACTERISTIC_UUID || uuid.toString().lowercase().startsWith(CHAR_PREFIX)

    /**
     * Standard CRC-16/CCITT-FALSE: poly `0x1021`, init `0xFFFF`, no reflection, no final XOR.
     * Check vector: `"123456789"` → `0x29B1`.
     */
    fun crc16CcittFalse(data: ByteArray, length: Int = data.size): Int {
        var crc = 0xFFFF
        val safeLen = length.coerceIn(0, data.size)
        for (i in 0 until safeLen) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            for (bit in 0 until 8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021) and 0xFFFF
                } else {
                    (crc shl 1) and 0xFFFF
                }
            }
        }
        return crc and 0xFFFF
    }

    /**
     * Wraps up to 18 payload bytes into a fixed 20-byte `RE_DISP` frame
     * with trailing big-endian CRC-16/CCITT-FALSE.
     */
    fun buildFrame(payload: ByteArray): ByteArray {
        val frame = ByteArray(FRAME_LENGTH)
        val copyLen = payload.size.coerceAtMost(PAYLOAD_LENGTH)
        System.arraycopy(payload, 0, frame, 0, copyLen)
        val crc = crc16CcittFalse(frame, PAYLOAD_LENGTH)
        frame[18] = ((crc shr 8) and 0xFF).toByte()
        frame[19] = (crc and 0xFF).toByte()
        return frame
    }

    fun hasValidCrc(frame: ByteArray): Boolean {
        if (frame.size != FRAME_LENGTH) return false
        val expected = crc16CcittFalse(frame, PAYLOAD_LENGTH)
        val actual = ((frame[18].toInt() and 0xFF) shl 8) or (frame[19].toInt() and 0xFF)
        return expected == actual
    }

    /** `PKT_PIN_SHOW`: `21 01` + zero-padding + CRC-16/CCITT-FALSE (20 bytes). */
    fun encodeShowPinFrame(): ByteArray =
        buildFrame(byteArrayOf(CMD_PAIRING_CTRL.toByte(), SUBCMD_PIN_SHOW.toByte()))

    /** `PKT_CLOSE`: `21 00` + zero-padding + CRC-16/CCITT-FALSE (20 bytes). */
    fun encodeCloseOrResumeFrame(): ByteArray =
        buildFrame(byteArrayOf(CMD_PAIRING_CTRL.toByte(), SUBCMD_CLOSE_RESUME.toByte()))

    /** `0x03`: Ping firmware frame (sent twice on known-device handshake). */
    fun encodePingFirmwareFrame(): ByteArray =
        buildFrame(byteArrayOf(CMD_PING_FIRMWARE.toByte()))

    /**
     * `0x20` + ASCII/digit bytes for submitting the 6-digit PIN shown on the Pod display.
     * Returns null if input does not contain 4–6 numeric digits.
     */
    fun encodePinSubmitFrame(pinRaw: String): ByteArray? {
        val digits = pinRaw.filter { it.isDigit() }
        if (digits.length !in 4..6) return null
        val payload = ByteArray(1 + digits.length)
        payload[0] = CMD_PIN_SUBMIT.toByte()
        for (i in digits.indices) {
            payload[1 + i] = digits[i].digitToInt().toByte()
        }
        return buildFrame(payload)
    }

    /** `0x50`: Set time frame (hour, minute, second, day, month, year offset from 2000). */
    fun encodeSetTimeFrame(
        hour24: Int,
        minute: Int,
        second: Int,
        dayOfMonth: Int,
        month1To12: Int,
        yearFull: Int
    ): ByteArray {
        val payload = byteArrayOf(
            CMD_SET_TIME.toByte(),
            hour24.coerceIn(0, 23).toByte(),
            minute.coerceIn(0, 59).toByte(),
            second.coerceIn(0, 59).toByte(),
            dayOfMonth.coerceIn(1, 31).toByte(),
            month1To12.coerceIn(1, 12).toByte(),
            (yearFull - 2000).coerceIn(0, 99).toByte()
        )
        return buildFrame(payload)
    }

    /**
     * `0x10 0x11`: Primary 20-byte navigation update frame with screen ID, distance,
     * primary/secondary maneuver bytes, ETA, and display flags.
     */
    fun encodeNavFrame(
        state: PodDisplayState,
        useImperial: Boolean,
        etaMode: EtaDisplayMode,
        nightMode: NightDisplayMode
    ): ByteArray {
        val distMeters = state.distanceToTurnMeters.toLong().coerceIn(0L, 0xFFFFFFL)
        val etaMin = state.etaMinutes.coerceIn(0, 65535)
        val remTenthsKm = (state.remainingDistanceMeters / 100.0).toInt().coerceIn(0, 65535)
        val screenId = when {
            !state.isNavigating -> 0x00
            state.isArrived -> 0x04
            state.isRerouting || state.isOffRoute -> 0x03
            else -> 0x01
        }
        val flags = (if (useImperial) 0x01 else 0x00) or
            (if (nightMode == NightDisplayMode.STEALTH_NIGHT || nightMode == NightDisplayMode.COCKPIT_DARK) 0x02 else 0x00) or
            (if (state.isExceedingSpeedLimit()) 0x04 else 0x00)

        val payload = byteArrayOf(
            CMD_NAV.toByte(),
            SUBCMD_NAV_UPDATE.toByte(),
            screenId.toByte(),
            state.primaryManeuver.bleOpcode,
            (state.nextManeuver?.bleOpcode ?: ManeuverType.IDLE_CLOCK.bleOpcode),
            state.roundaboutExit.coerceIn(0, 12).toByte(),
            ((distMeters shr 16) and 0xFF).toByte(),
            ((distMeters shr 8) and 0xFF).toByte(),
            (distMeters and 0xFF).toByte(),
            ((etaMin shr 8) and 0xFF).toByte(),
            (etaMin and 0xFF).toByte(),
            ((remTenthsKm shr 8) and 0xFF).toByte(),
            (remTenthsKm and 0xFF).toByte(),
            etaMode.bleModeId,
            (state.speedLimitKph ?: 0).coerceIn(0, 255).toByte(),
            flags.toByte(),
            0x00,
            0x00
        )
        return buildFrame(payload)
    }

    /** Parses incoming notification frames from `01FF0101-…`. */
    fun parsePodResponse(bytes: ByteArray): PodResponse? {
        if (bytes.isEmpty()) return null
        val hex = TripperProtocolEncoder.toHexString(bytes)
        val opcode = bytes[0].toInt() and 0xFF
        val statusByte = if (bytes.size > 1) bytes[1].toInt() and 0xFF else 0
        return when (opcode) {
            CMD_NAV -> PodResponse.NavAck(rawHex = hex, statusByte = statusByte)
            CMD_PING_FIRMWARE -> {
                val ver = if (bytes.size >= 4) {
                    "${bytes[1].toInt() and 0xFF}.${bytes[2].toInt() and 0xFF}.${bytes[3].toInt() and 0xFF}"
                } else {
                    "byte=$statusByte"
                }
                PodResponse.FirmwareInfo(rawHex = hex, versionHint = ver)
            }
            CMD_PIN_SUBMIT, CMD_PAIRING_CTRL -> PodResponse.PairingEvent(
                rawHex = hex,
                opcode = opcode,
                statusByte = statusByte
            )
            else -> PodResponse.Unknown(rawHex = hex, opcode = opcode)
        }
    }
}
