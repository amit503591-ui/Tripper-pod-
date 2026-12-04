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

    @Test
    fun githubUpdateValidationVersionAndChecksumWork() {
        assertEquals(
            "owner/tripper-sync",
            com.example.data.update.GitHubUpdateRepository.normalizeRepositorySlug("https://github.com/owner/tripper-sync.git")
        )
        assertEquals(
            "owner/tripper-sync",
            com.example.data.update.GitHubUpdateRepository.normalizeRepositorySlug("owner/tripper-sync")
        )
        assertEquals(
            null,
            com.example.data.update.GitHubUpdateRepository.normalizeRepositorySlug("owner/../evil")
        )
        assertEquals(
            null,
            com.example.data.update.GitHubUpdateRepository.normalizeRepositorySlug("https://evil.example.com/a/b")
        )

        assertTrue(
            com.example.data.update.GitHubUpdateRepository.isTrustedGitHubUrl(
                "https://github.com/owner/repo/releases/download/v1.1.0/TripperSync-v1.1.0-release.apk"
            )
        )
        assertFalse(
            com.example.data.update.GitHubUpdateRepository.isTrustedGitHubUrl(
                "http://github.com/owner/repo/releases/download/v1.1.0/app.apk"
            )
        )
        assertFalse(
            com.example.data.update.GitHubUpdateRepository.isTrustedGitHubUrl(
                "https://evil.example.com/app.apk"
            )
        )

        assertTrue(com.example.data.update.GitHubUpdateRepository.isNewerVersion("v1.1.0", "1.0"))
        assertTrue(com.example.data.update.GitHubUpdateRepository.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(com.example.data.update.GitHubUpdateRepository.isNewerVersion("v1.0.0", "1.0"))
        assertFalse(com.example.data.update.GitHubUpdateRepository.isNewerVersion("v0.9.5", "1.0"))

        val fakeHash = "a".repeat(64)
        val sums = "$fakeHash  TripperSync-v1.1.0-release.apk\n"
        assertEquals(
            fakeHash,
            com.example.data.update.GitHubUpdateRepository.findExpectedSha256(
                sums,
                "TripperSync-v1.1.0-release.apk"
            )
        )
    }

    @Test
    fun devicePermissionStateEvaluatesCoreReadiness() {
        val missing = com.example.domain.model.DevicePermissionState(
            hasBluetoothPermissions = false,
            isBluetoothEnabled = true,
            hasFineLocation = false,
            hasCoarseLocation = false
        )
        assertFalse(missing.allCoreRidePermissionsGranted)
        assertEquals(2, missing.missingCoreCount)

        val ready = com.example.domain.model.DevicePermissionState(
            hasBluetoothPermissions = true,
            isBluetoothEnabled = true,
            hasFineLocation = true,
            hasCoarseLocation = true,
            isLocationServicesEnabled = true
        )
        assertTrue(ready.allCoreRidePermissionsGranted)
        assertTrue(ready.isReadyForBleScan)
        assertEquals(0, ready.missingCoreCount)
    }

    @Test
    fun bleTripperMatchingAndGattDiagnosticsWork() {
        assertTrue(com.example.data.ble.TripperBleManager.isLikelyTripperName("RE_DISP"))
        assertTrue(com.example.data.ble.TripperBleManager.isLikelyTripperName("Royal Enfield Tripper"))
        assertTrue(com.example.data.ble.TripperBleManager.isLikelyTripperName("Meteor 350 Pod"))
        assertTrue(com.example.data.ble.TripperBleManager.isLikelyTripperName("Hunter 350"))
        assertFalse(com.example.data.ble.TripperBleManager.isLikelyTripperName("JBL Flip 6"))
        assertFalse(com.example.data.ble.TripperBleManager.isLikelyTripperName(""))

        assertTrue(
            TripperProtocolEncoder.isStandardBluetoothSigInfrastructureService(
                TripperProtocolEncoder.GENERIC_ACCESS_SERVICE_UUID
            )
        )
        assertTrue(
            TripperProtocolEncoder.isStandardBluetoothSigInfrastructureService(
                TripperProtocolEncoder.GENERIC_ATTRIBUTE_SERVICE_UUID
            )
        )
        assertFalse(
            TripperProtocolEncoder.isStandardBluetoothSigInfrastructureService(
                TripperProtocolEncoder.RE_TRIPPER_SERVICE_UUID
            )
        )
        assertFalse(
            TripperProtocolEncoder.isStandardBluetoothSigInfrastructureService(
                TripperProtocolEncoder.NORDIC_UART_SERVICE_UUID
            )
        )

        assertTrue(TripperProtocolEncoder.describeGattStatus(133).contains("133"))
        assertTrue(TripperProtocolEncoder.describeGattStatus(8).contains("timeout", ignoreCase = true))
        assertTrue(TripperProtocolEncoder.describeGattStatus(5).contains("PIN", ignoreCase = true))
        assertTrue(TripperProtocolEncoder.describeGattStatus(19).contains("Royal Enfield", ignoreCase = true))
    }
}
