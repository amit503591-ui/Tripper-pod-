package com.example

import com.example.data.ble.TripperProtocolEncoder
import com.example.data.routing.NavigationRepository
import com.example.domain.model.ActiveTripRecorderState
import com.example.domain.model.ClockTheme
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.GeoPoint
import com.example.domain.model.ManeuverType
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDialTheme
import com.example.domain.model.PodDisplayState
import com.example.domain.model.PodMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fast host-side unit tests for overspeed detection, trip recorder math, custom themes, and BLE protocol framing.
 */
class ExampleUnitTest {

    @Test
    fun overspeedDetectionRespectsToleranceAndLimit() {
        val over = PodDisplayState(speedMps = 22.0f, speedLimitKph = 60) // 79.2 km/h
        assertTrue(over.isExceedingSpeedLimit(toleranceKph = 3))
        assertEquals(19, over.speedOverLimitKph(toleranceKph = 3))
        assertFalse(over.isExceedingSpeedLimit(toleranceKph = 20))
        assertEquals(0, over.speedOverLimitKph(toleranceKph = 20))

        val withinTolerance = PodDisplayState(speedMps = 17.2f, speedLimitKph = 60) // 61.9 km/h
        assertFalse(withinTolerance.isExceedingSpeedLimit(toleranceKph = 3))
        assertTrue(withinTolerance.isExceedingSpeedLimit(toleranceKph = 0))

        val noLimit = PodDisplayState(speedMps = 30.0f, speedLimitKph = null)
        assertFalse(noLimit.isExceedingSpeedLimit(toleranceKph = 0))
        assertEquals(0, noLimit.speedOverLimitKph(toleranceKph = 0))
    }

    @Test
    fun expandedPodAndClockThemesHaveUniqueIds() {
        assertEquals(8, PodDialTheme.entries.size)
        assertEquals(7, ClockTheme.entries.size)
        assertEquals(
            ClockTheme.entries.size,
            ClockTheme.entries.map { it.bleThemeId }.toSet().size
        )
    }

    @Test
    fun activeTripRecorderAverageSpeedAndHaversineWork() {
        val rec = ActiveTripRecorderState(
            isRecording = true,
            elapsedSeconds = 1800L, // 0.5 hr
            distanceMeters = 25_000.0 // 25 km
        )
        assertEquals(50f, rec.avgSpeedKph, 0.01f)

        val idle = ActiveTripRecorderState(isRecording = false, elapsedSeconds = 0L, distanceMeters = 1000.0)
        assertEquals(0f, idle.avgSpeedKph, 0.001f)

        val dist = NavigationRepository.haversineMeters(
            GeoPoint(12.9716, 77.5946),
            GeoPoint(12.9816, 77.5946)
        )
        assertTrue(dist in 1050.0..1150.0)
    }

    @Test
    fun protocolEncoderAndBatteryParsingWork() {
        val navFrame = TripperProtocolEncoder.encodeNavigationFrame(
            state = PodDisplayState(
                podMode = PodMode.NAVIGATION,
                isNavigating = true,
                primaryManeuver = ManeuverType.RIGHT,
                distanceToTurnMeters = 320.0,
                roadName = "NH-44",
                etaMinutes = 12,
                remainingDistanceMeters = 5400.0,
                speedLimitKph = 80
            ),
            useImperial = false,
            etaMode = EtaDisplayMode.TIME_AND_DISTANCE,
            nightMode = NightDisplayMode.COCKPIT_DARK
        )
        assertEquals(TripperProtocolEncoder.computeCrc8(navFrame, navFrame.size - 1), navFrame.last())

        val bas = TripperProtocolEncoder.parseBatteryServiceValue(byteArrayOf(78))
        assertNotNull(bas)
        assertEquals(78, bas!!.percent)
    }
}
