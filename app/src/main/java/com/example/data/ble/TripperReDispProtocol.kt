package com.example.data.ble

import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.ManeuverType
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDisplayState
import java.util.Calendar
import java.util.UUID

/**
 * Royal Enfield Tripper Pod (`RE_DISP`) re-engineered BLE protocol implementation.
 *
 * Cross-validated against Royal Enfield reprime (`com.royalenfield.reprime`) and
 * Super TripperPod v2.1 (`com.supertripper.app`):
 *  - Primary Service UUID: `01FF0100-BA5E-F4EE-5CA1-EB1E5E4B1CE0`
 *  - Bidirectional Char UUID (Write + Notify): `01FF0101-BA5E-F4EE-5CA1-EB1E5E4B1CE0`
 *  - Write mode: Write-with-response (`WRITE_TYPE_DEFAULT`), 80 ms inter-packet delay
 *  - Fixed 20-byte frames: 18-byte zero-padded payload + 2-byte CRC-16/CCITT-FALSE (big-endian)
 *  - Verified commands:
 *      - `0x03`: Ping firmware version (`OS_VERSION`, BCD nibbles)
 *      - `0x10 0x11`: Navigation (`sendManeuverToTripper`), stop, idle, loading screen, compass
 *      - `0x20`: Submit 6-digit pairing PIN as ASCII bytes (`'0'..'9'`)
 *      - `0x21 0x00`: Close / resume session (`PKT_CLOSE`)
 *      - `0x21 0x01`: Show 6-digit pairing PIN on Pod (`PKT_PIN_SHOW`)
 *      - `0x30`: Ping waypoint (`PKT_PING_WP`)
 *      - `0x40 0x05`: Phone call icon keepalive (`PKT_CALL_ICON_KEEPALIVE`)
 *      - `0x50`: Set time (`[0x50, hour24, minute, if (is24h) 0 else 1]`)
 */
object TripperReDispProtocol {

    val SERVICE_UUID: UUID = UUID.fromString("01ff0100-ba5e-f4ee-5ca1-eb1e5e4b1ce0")
    val CHARACTERISTIC_UUID: UUID = UUID.fromString("01ff0101-ba5e-f4ee-5ca1-eb1e5e4b1ce0")

    private const val SERVICE_PREFIX = "01ff0100-"
    private const val CHAR_PREFIX = "01ff0101-"

    const val FRAME_LENGTH = 20
    const val PAYLOAD_LENGTH = 18
    const val WRITE_DELAY_MS = 80L
    const val KEEPALIVE_INTERVAL_MS = 1_000L

    // Handshake timing constants (from TripperBleManager.startHandshake / o12.N)
    const val HANDSHAKE_POST_CCCD_DELAY_MS = 200L
    const val HANDSHAKE_PIN_PROMPT_DELAY_MS = 300L
    const val HANDSHAKE_AFTER_CLOSE_DELAY_MS = 200L
    const val HANDSHAKE_AFTER_TIME_DELAY_MS = 150L
    const val HANDSHAKE_AFTER_PING_DELAY_MS = 300L

    // Verified command opcodes (byte 0)
    const val CMD_PING_FIRMWARE = 0x03
    const val CMD_NAV = 0x10
    const val SUBCMD_NAV_UPDATE = 0x11
    const val CMD_PIN_SUBMIT = 0x20
    const val CMD_HANDSHAKE = 0x21
    const val SUBCMD_CLOSE_RESUME = 0x00
    const val SUBCMD_PIN_SHOW = 0x01
    const val CMD_PING_WAYPOINT = 0x30
    const val CMD_KEEPALIVE = 0x40
    const val SUBCMD_CALL_ICON_KEEPALIVE = 0x05
    const val SUBCMD_LOCKED_KEEPALIVE = 0x42
    const val CMD_SET_TIME = 0x50

    // Verified screen / special icon bytes (byte 2 on 0x10 0x11)
    const val SCREEN_STOP = 0x1C
    const val SCREEN_IDLE = 0x3C
    const val SCREEN_RECALC = 0x3D
    const val SCREEN_COMPASS = 0x41

    // Road classification bytes (byte 10)
    const val ROAD_HIGHWAY = 0x31
    const val ROAD_STREET = 0x41
    const val ROAD_AVENUE = 0x42

    // Verified response opcodes (Pod → Phone on 01FF0101)
    const val RESP_NACK = 0x02
    const val RESP_OS_VERSION = 0x03
    const val RESP_NAV_ACK = 0x10
    const val RESP_AUTH = 0x20
    const val RESP_SESSION = 0x21
    const val RESP_SERIAL = 0x30
    const val RESP_TIME_ACK = 0x50

    // Non-clockwise compass sector lookup from decompiled RE smali (N, NW, W, SE, S, SW, E, NE)
    private val COMPASS_SECTOR_TABLE = intArrayOf(
        0x10, 0x50, 0x20, 0x70, 0x40, 0x80, 0x30, 0x60
    )

    sealed class PodResponse {
        abstract val rawHex: String

        data class Nack(override val rawHex: String, val statusByte: Int) : PodResponse()
        data class FirmwareInfo(override val rawHex: String, val versionHint: String) : PodResponse()
        data class NavAck(override val rawHex: String, val statusByte: Int) : PodResponse()
        data class Auth(override val rawHex: String, val accepted: Boolean, val statusByte: Int) : PodResponse()
        data class SessionEvent(override val rawHex: String, val statusByte: Int) : PodResponse()
        data class SerialInfo(override val rawHex: String, val serial: String) : PodResponse()
        data class TimeAck(override val rawHex: String, val statusByte: Int) : PodResponse()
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

    /** `PKT_PIN_SHOW`: `21 01 00 … 50 A7`. */
    fun encodeShowPinFrame(): ByteArray =
        buildFrame(byteArrayOf(CMD_HANDSHAKE.toByte(), SUBCMD_PIN_SHOW.toByte()))

    /** `PKT_CLOSE`: `21 00 00 … 40 45` (resume session for known device). */
    fun encodeCloseOrResumeFrame(): ByteArray =
        buildFrame(byteArrayOf(CMD_HANDSHAKE.toByte(), SUBCMD_CLOSE_RESUME.toByte()))

    /** `PKT_PING_FW`: `03 00 00 … 45 D9`. */
    fun encodePingFirmwareFrame(): ByteArray =
        buildFrame(byteArrayOf(CMD_PING_FIRMWARE.toByte()))

    /** `PKT_PING_WP`: `30 00 00 … 42 8B`. */
    fun encodePingWaypointFrame(): ByteArray =
        buildFrame(byteArrayOf(CMD_PING_WAYPOINT.toByte()))

    /** `PKT_STOP_NAV`: `10 11 1C 00 00 01 00 FF 00 … F7 82`. */
    fun encodeStopNavFrame(): ByteArray =
        buildFrame(
            byteArrayOf(
                CMD_NAV.toByte(),
                SUBCMD_NAV_UPDATE.toByte(),
                SCREEN_STOP.toByte(),
                0x00,
                0x00,
                0x01,
                0x00,
                0xFF.toByte()
            )
        )

    /**
     * `PKT_NAV_IDLE`: `10 11 3C 00 00 04 40 15 00 00 41 00 04 03 00 00 00 00 10 50`.
     * Shown on the Pod when connected without an active route.
     */
    fun encodeNavIdleFrame(): ByteArray =
        buildFrame(
            byteArrayOf(
                CMD_NAV.toByte(),
                SUBCMD_NAV_UPDATE.toByte(),
                SCREEN_IDLE.toByte(),
                0x00,
                0x00,
                0x04,
                0x40,
                0x15,
                0x00,
                0x00,
                ROAD_STREET.toByte(),
                0x00,
                0x04,
                0x03
            )
        )

    /** `TripperBleManager.sendLoadingScreen`: sent on connect before handshake. */
    fun encodeLoadingScreenFrame(nightMode: Boolean = false): ByteArray =
        buildFrame(
            byteArrayOf(
                CMD_NAV.toByte(),
                SUBCMD_NAV_UPDATE.toByte(),
                SCREEN_STOP.toByte(),
                0x00,
                0x00,
                0x00,
                if (nightMode) 0x01 else 0x00
            )
        )

    /**
     * `0x20` + up to 6 **ASCII** digit bytes (`'0'..'9'`, `0x30..0x39`).
     * Returns null if input does not contain 4–6 numeric digits.
     */
    fun encodePinSubmitFrame(pinRaw: String): ByteArray? {
        val digits = pinRaw.filter { it.isDigit() }
        if (digits.length !in 4..6) return null
        val payload = ByteArray(1 + digits.length)
        payload[0] = CMD_PIN_SUBMIT.toByte()
        for (i in digits.indices) {
            payload[1 + i] = digits[i].code.toByte()
        }
        return buildFrame(payload)
    }

    /**
     * `TripperProtocol.buildSetTimePacket` (`0x50`):
     * `[0x50, hour24, minute, if (is24h) 0x00 else 0x01, 0..0, crc16]`.
     * Byte 3 is inverted: `0` = 24-hour mode, `1` = 12-hour AM/PM mode.
     */
    fun encodeSetTimeFrame(
        hour24: Int,
        minute: Int,
        is24h: Boolean = true
    ): ByteArray {
        val payload = byteArrayOf(
            CMD_SET_TIME.toByte(),
            hour24.coerceIn(0, 23).toByte(),
            minute.coerceIn(0, 59).toByte(),
            if (is24h) 0x00 else 0x01
        )
        return buildFrame(payload)
    }

    /** Encodes distance as `(hi, lo, scale)`: `< 1000 m` scale `0x01`, `>= 1000 m` hundreds of meters scale `0x02`. */
    fun encodeDistance(meters: Int): Triple<Byte, Byte, Byte> {
        val clamped = meters.coerceIn(0, 0xFFFF)
        return if (clamped < 1000) {
            Triple(
                ((clamped shr 8) and 0xFF).toByte(),
                (clamped and 0xFF).toByte(),
                0x01
            )
        } else {
            val scaled = clamped / 100
            Triple(
                ((scaled shr 8) and 0xFF).toByte(),
                (scaled and 0xFF).toByte(),
                0x02
            )
        }
    }

    /** Approach intensity (`byte 6`) for `sendManeuverToTripper`, with optional `+1` night-mode bit. */
    fun calcIntensity(meters: Int, nightMode: Boolean = false): Int {
        val base = when {
            meters <= 10 -> 0x50
            meters <= 20 -> 0x40
            meters <= 45 -> 0x30
            meters <= 70 -> 0x20
            meters <= 95 -> 0x10
            else -> 0x00
        }
        return if (nightMode) base + 1 else base
    }

    /** Maps app `ManeuverType` to the cross-validated `RE_DISP` `NavManeuver.toByte()` value. */
    fun maneuverToReDispByte(maneuver: ManeuverType, roundaboutExit: Int = 0): Int = when (maneuver) {
        ManeuverType.IDLE_CLOCK, ManeuverType.DEPART -> SCREEN_IDLE
        ManeuverType.STRAIGHT -> 0x00
        ManeuverType.SLIGHT_LEFT, ManeuverType.LEFT -> 0x18
        ManeuverType.SHARP_LEFT -> 0x19
        ManeuverType.U_TURN_LEFT, ManeuverType.U_TURN_RIGHT -> 0x1A
        ManeuverType.RIGHT -> 0x20
        ManeuverType.SHARP_RIGHT -> 0x1F
        ManeuverType.SLIGHT_RIGHT -> 0x22
        ManeuverType.FORK_LEFT -> 0x16
        ManeuverType.FORK_RIGHT -> 0x17
        ManeuverType.MERGE -> 0x08
        ManeuverType.ROUNDABOUT -> if (roundaboutExit in 1..9) 0x0A + roundaboutExit else 0x30
        ManeuverType.ARRIVE -> SCREEN_RECALC
        ManeuverType.REROUTING -> SCREEN_STOP
    }

    /** Maps compass bearing in degrees to the non-clockwise `RE_DISP` smali sector byte. */
    fun bearingToDirection(bearingDegrees: Float): Int {
        val normalized = (((bearingDegrees.toDouble() + 22.5) % 360.0) + 360.0) % 360.0
        val sector = (normalized / 45.0).toInt() % 8
        return COMPASS_SECTOR_TABLE[sector] and 0xFF
    }

    /** `TripperProtocol.buildCompassPacket` (`0x10 0x11`, byte 2 = `0x41`). */
    fun encodeCompassFrame(bearingDegrees: Float, nightMode: Boolean = false): ByteArray {
        val payload = ByteArray(PAYLOAD_LENGTH)
        payload[0] = CMD_NAV.toByte()
        payload[1] = SUBCMD_NAV_UPDATE.toByte()
        payload[2] = SCREEN_COMPASS.toByte()
        payload[6] = if (nightMode) 0x01 else 0x00
        payload[7] = 0xFF.toByte()
        payload[11] = 0xFF.toByte()
        payload[12] = 0xFF.toByte()
        payload[13] = 0xFF.toByte()
        payload[14] = bearingToDirection(bearingDegrees).toByte()
        return buildFrame(payload)
    }

    /**
     * `InternalMapManager.sendManeuverToTripper` extended `0x10 0x11` layout:
     *  - `[2]`: current maneuver byte (`0x1C` reroute/stop, `0x3D` arrive)
     *  - `[3..5]`: `encodeDistance(distMeters)` (`hi, lo, scale`)
     *  - `[6]`: `calcIntensity(distMeters, nightMode)`
     *  - `[7]`: next maneuver byte (`0xFF` if none)
     *  - `[8..9]`: `0xFF, 0xFF`
     *  - `[10]`: road type (`0x41` street)
     *  - `[11..13]`: ETA duration, arrival time, encoded total distance, or `0xFF 0xFF 0xFF`
     */
    fun encodeNavFrame(
        state: PodDisplayState,
        useImperial: Boolean,
        etaMode: EtaDisplayMode,
        nightMode: NightDisplayMode,
        use24HourClock: Boolean = true,
        arrivalHour24: Int? = null,
        arrivalMinute: Int? = null
    ): ByteArray {
        if (!state.isNavigating) return encodeNavIdleFrame()

        val distMeters = state.distanceToTurnMeters.toInt().coerceIn(0, 0xFFFF)
        val remainingMeters = state.remainingDistanceMeters.toInt().coerceIn(0, 0xFFFF)
        val etaMin = state.etaMinutes.coerceAtLeast(0)
        val isNight = nightMode == NightDisplayMode.STEALTH_NIGHT ||
            nightMode == NightDisplayMode.COCKPIT_DARK

        val curByte = when {
            state.isRerouting || state.isOffRoute -> SCREEN_STOP
            state.isArrived -> SCREEN_RECALC
            else -> maneuverToReDispByte(state.primaryManeuver, state.roundaboutExit)
        }
        val nextByte = state.nextManeuver?.let {
            maneuverToReDispByte(it, state.roundaboutExit)
        } ?: 0xFF

        val (distHi, distLo, distScale) = encodeDistance(distMeters)
        val payload = ByteArray(PAYLOAD_LENGTH)
        payload[0] = CMD_NAV.toByte()
        payload[1] = SUBCMD_NAV_UPDATE.toByte()
        payload[2] = curByte.toByte()
        payload[3] = distHi
        payload[4] = distLo
        payload[5] = distScale
        payload[6] = calcIntensity(distMeters, isNight).toByte()
        payload[7] = nextByte.toByte()
        payload[8] = 0xFF.toByte()
        payload[9] = 0xFF.toByte()
        payload[10] = ROAD_STREET.toByte()

        when (etaMode) {
            EtaDisplayMode.ARRIVAL_AND_DISTANCE,
            EtaDisplayMode.ARRIVAL_TIME_ONLY -> {
                if (etaMin > 0 || (arrivalHour24 != null && arrivalMinute != null)) {
                    val (h24, min) = if (arrivalHour24 != null && arrivalMinute != null) {
                        arrivalHour24.coerceIn(0, 23) to arrivalMinute.coerceIn(0, 59)
                    } else {
                        val cal = Calendar.getInstance()
                        cal.add(Calendar.MINUTE, etaMin)
                        cal.get(Calendar.HOUR_OF_DAY) to cal.get(Calendar.MINUTE)
                    }
                    val encodedHour = if (use24HourClock) {
                        h24
                    } else {
                        val h12 = when {
                            h24 == 0 -> 12
                            h24 > 12 -> h24 - 12
                            else -> h24
                        }
                        h12 + if (h24 >= 12) 0x40 else 0x80
                    }
                    payload[11] = encodedHour.toByte()
                    payload[12] = min.toByte()
                    payload[13] = 0x01
                } else if (remainingMeters > 0) {
                    val (rHi, rLo, rScale) = encodeDistance(remainingMeters)
                    payload[11] = rHi
                    payload[12] = rLo
                    payload[13] = rScale
                } else {
                    payload[11] = 0xFF.toByte()
                    payload[12] = 0xFF.toByte()
                    payload[13] = 0xFF.toByte()
                }
            }
            EtaDisplayMode.TIME_AND_DISTANCE,
            EtaDisplayMode.TIME_ONLY -> {
                if (etaMin > 0) {
                    payload[11] = (etaMin / 60).coerceIn(0, 23).toByte()
                    payload[12] = (etaMin % 60).coerceIn(0, 59).toByte()
                    payload[13] = 0x01
                } else if (remainingMeters > 0) {
                    val (rHi, rLo, rScale) = encodeDistance(remainingMeters)
                    payload[11] = rHi
                    payload[12] = rLo
                    payload[13] = rScale
                } else {
                    payload[11] = 0xFF.toByte()
                    payload[12] = 0xFF.toByte()
                    payload[13] = 0xFF.toByte()
                }
            }
            EtaDisplayMode.DISTANCE_ONLY -> {
                if (remainingMeters > 0) {
                    val (rHi, rLo, rScale) = encodeDistance(remainingMeters)
                    payload[11] = rHi
                    payload[12] = rLo
                    payload[13] = rScale
                } else {
                    payload[11] = 0xFF.toByte()
                    payload[12] = 0xFF.toByte()
                    payload[13] = 0xFF.toByte()
                }
            }
        }
        return buildFrame(payload)
    }

    /**
     * `PKT_CALL_ICON_KEEPALIVE`: `40 05 00 … [CRC-16 BE]`.
     * Transmitted every 1000 ms while a phone call is active. The real `RE_DISP`
     * hardware displays a phone-call icon rather than caller-name text.
     */
    fun encodeCallIconKeepaliveFrame(): ByteArray =
        buildFrame(byteArrayOf(CMD_KEEPALIVE.toByte(), SUBCMD_CALL_ICON_KEEPALIVE.toByte()))

    /**
     * Maps call alert state to the verified `RE_DISP` frames (`0x40 0x05` call icon when active,
     * `PKT_STOP_NAV` when cleared).
     */
    fun encodeCallerAlertFrame(callerName: String, isActive: Boolean): ByteArray =
        if (isActive) encodeCallIconKeepaliveFrame() else encodeStopNavFrame()

    /** Decodes a single BCD-packed version byte (`0x12` → `12`, `0x10` → `10`). */
    fun parseBcdVersionByte(byte: Byte): Int {
        val unsigned = byte.toInt() and 0xFF
        return ((unsigned shr 4) * 10) + (unsigned and 0x0F)
    }

    /** Parses incoming notification frames from `01FF0101-…` (`TripperProtocol.parseResponse`). */
    fun parsePodResponse(bytes: ByteArray): PodResponse? {
        if (bytes.isEmpty()) return null
        val hex = TripperProtocolEncoder.toHexString(bytes)
        val opcode = bytes[0].toInt() and 0xFF
        val statusByte = if (bytes.size > 1) bytes[1].toInt() and 0xFF else 0
        return when (opcode) {
            RESP_NACK -> PodResponse.Nack(rawHex = hex, statusByte = statusByte)
            RESP_OS_VERSION -> {
                val ver = if (bytes.size >= 3) {
                    "${parseBcdVersionByte(bytes[1])}.${parseBcdVersionByte(bytes[2])}"
                } else {
                    "byte=$statusByte"
                }
                PodResponse.FirmwareInfo(rawHex = hex, versionHint = ver)
            }
            RESP_NAV_ACK -> PodResponse.NavAck(rawHex = hex, statusByte = statusByte)
            RESP_AUTH -> PodResponse.Auth(
                rawHex = hex,
                accepted = bytes.size > 1 && statusByte == 0x01,
                statusByte = statusByte
            )
            RESP_SESSION -> PodResponse.SessionEvent(rawHex = hex, statusByte = statusByte)
            RESP_SERIAL -> {
                val serial = buildString {
                    val limit = minOf(8, bytes.size)
                    for (i in 1 until limit) {
                        val c = bytes[i].toInt() and 0xFF
                        if (c == 0) break
                        if (c in 0x20..0x7E) append(c.toChar())
                    }
                }
                PodResponse.SerialInfo(rawHex = hex, serial = serial)
            }
            RESP_TIME_ACK -> PodResponse.TimeAck(rawHex = hex, statusByte = statusByte)
            else -> PodResponse.Unknown(rawHex = hex, opcode = opcode)
        }
    }
}
