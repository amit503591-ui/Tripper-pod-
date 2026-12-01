package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ble.TripperProtocolEncoder
import com.example.domain.model.ClockTheme
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.ManeuverType
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDialTheme
import com.example.domain.model.PodDisplayState
import com.example.domain.model.PodMode
import com.example.ui.TripperViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun readAppNameMatchesTripperSync() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Tripper Sync", appName)
    }

    @Test
    fun tripperViewModelInstantiatesCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = TripperViewModel(app)
        assertNotNull(vm.podDisplay.value)
        assertEquals(PodMode.CLOCK, vm.podDisplay.value.podMode)
        vm.setPodMode(PodMode.COMPASS)
        assertEquals(PodMode.COMPASS, vm.podDisplay.value.podMode)
    }

    @Test
    fun protocolEncoderBuildsValidCrcFrame() {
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
        assertTrue(navFrame.size > 18)
        assertEquals(0x52.toByte(), navFrame[0])
        assertEquals(0x45.toByte(), navFrame[1])
        val expectedCrc = TripperProtocolEncoder.computeCrc8(navFrame, navFrame.size - 1)
        assertEquals(expectedCrc, navFrame.last())

        val clockFrame = TripperProtocolEncoder.encodeClockFrame(
            14, 35, 10, ClockTheme.HERITAGE_ANALOG, NightDisplayMode.STEALTH_NIGHT
        )
        assertEquals(10, clockFrame.size)
        assertEquals(TripperProtocolEncoder.computeCrc8(clockFrame, 9), clockFrame.last())
    }

    @Test
    fun batteryServiceAndTelemetryParsingWorks() {
        val bas = TripperProtocolEncoder.parseBatteryServiceValue(byteArrayOf(78))
        assertNotNull(bas)
        assertEquals(78, bas!!.percent)
        assertEquals("BLE BAS", bas.sourceLabel)

        val encodedTelemetry = TripperProtocolEncoder.encodeBatteryTelemetryFrame(
            percent = 18,
            isCharging = true,
            voltageMv = 12650
        )
        val parsed = TripperProtocolEncoder.parseCustomBatteryTelemetry(encodedTelemetry)
        assertNotNull(parsed)
        assertEquals(18, parsed!!.percent)
        assertTrue(parsed.isCharging)
        assertEquals(12650, parsed.voltageMv)
        assertEquals("Pod Telemetry", parsed.sourceLabel)
    }

    @Test
    fun overspeedDetectionAndCustomThemesWork() {
        val state = PodDisplayState(
            speedMps = 22.0f, // 79.2 km/h
            speedLimitKph = 60
        )
        assertTrue(state.isExceedingSpeedLimit(toleranceKph = 3))
        assertEquals(19, state.speedOverLimitKph(toleranceKph = 3))
        assertFalse(state.isExceedingSpeedLimit(toleranceKph = 20))

        // Verify expanded custom themes
        assertEquals(8, PodDialTheme.entries.size)
        assertEquals(7, ClockTheme.entries.size)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = TripperViewModel(app)
        vm.startManualTripRecording()
        assertTrue(vm.activeTripRecorder.value.isRecording)
        vm.stopAndSaveActiveTrip()
        assertFalse(vm.activeTripRecorder.value.isRecording)
    }
}
