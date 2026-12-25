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
            "amit503591-ui/Tripper-pod-",
            com.example.data.update.GitHubUpdateRepository.normalizeRepositorySlug("amit503591-ui/Tripper-pod-")
        )
        assertEquals(
            "amit503591-ui/Tripper-pod-",
            com.example.data.update.GitHubUpdateRepository.normalizeRepositorySlug("https://github.com/amit503591-ui/Tripper-pod-")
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
        assertTrue(com.example.data.update.GitHubUpdateRepository.isNewerVersion("v1.2.0", "1.2.0-beta.1"))
        assertFalse(com.example.data.update.GitHubUpdateRepository.isNewerVersion("v1.2.0-beta.1", "1.2.0"))
        assertFalse(com.example.data.update.GitHubUpdateRepository.isNewerVersion("v1.0.0", "1.0"))
        assertFalse(com.example.data.update.GitHubUpdateRepository.isNewerVersion("v0.9.5", "1.0"))

        assertEquals(
            "TripperSync-v1.2.0-arm64-v8a-release.apk",
            com.example.data.update.GitHubUpdateRepository.selectBestApkName(
                apkNames = listOf(
                    "TripperSync-v1.2.0-debug.apk",
                    "TripperSync-v1.2.0-x86_64-release.apk",
                    "TripperSync-v1.2.0-arm64-v8a-release.apk"
                ),
                supportedAbis = listOf("arm64-v8a", "armeabi-v7a")
            )
        )
        assertEquals(
            "TripperSync-v1.2.0-release.apk",
            com.example.data.update.GitHubUpdateRepository.selectBestApkName(
                apkNames = listOf(
                    "TripperSync-v1.2.0-debug.apk",
                    "TripperSync-v1.2.0-x86_64-release.apk",
                    "TripperSync-v1.2.0-release.apk"
                ),
                supportedAbis = listOf("arm64-v8a")
            )
        )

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

    @Test
    fun gpxImportAndExportRoundTripWorks() {
        val sampleGpx = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1">
              <trk>
                <name>Nandi Hills Sunday Ride</name>
                <trkseg>
                  <trkpt lat="12.9716" lon="77.5946" />
                  <trkpt lat="12.9816" lon="77.5946" />
                  <trkpt lat="12.9816" lon="77.6046" />
                </trkseg>
              </trk>
            </gpx>
        """.trimIndent()

        val parsed = com.example.data.routing.GpxCodec.parseGpxToRoute(sampleGpx).getOrThrow()
        assertEquals("Nandi Hills Sunday Ride", parsed.destinationName)
        assertTrue(parsed.isOfflineCached)
        assertEquals(3, parsed.polyline.size)
        assertTrue(parsed.steps.size >= 3) // Depart, Right Turn, Arrive
        assertEquals(ManeuverType.RIGHT, parsed.steps[1].maneuver)
        assertTrue(parsed.totalDistanceMeters > 2000.0)

        val record = com.example.domain.model.TripHistoryRecord(
            id = "trip-1",
            title = "Morning Run & Coffee",
            originName = "Home",
            destinationName = "Hills",
            startedAtMs = 1_700_000_000_000L,
            endedAtMs = 1_700_003_600_000L,
            durationSeconds = 3600L,
            distanceMeters = 45_000.0,
            avgSpeedKph = 45f,
            maxSpeedKph = 78f,
            trackPoints = parsed.polyline
        )
        val exported = com.example.data.routing.GpxCodec.exportTripToGpx(record)
        assertTrue(exported.contains("<name>Morning Run &amp; Coffee</name>"))
        assertTrue(exported.contains("lat=\"12.971600\""))
        val reParsed = com.example.data.routing.GpxCodec.parseGpxToRoute(exported).getOrThrow()
        assertEquals("Morning Run & Coffee", reParsed.destinationName)
        assertEquals(3, reParsed.polyline.size)
    }

    @Test
    fun maintenanceTaskCalculationsAndVoicePhrasesWork() {
        val chain = com.example.domain.model.MaintenanceTask(
            id = "chain",
            name = "Chain Clean & Lube",
            intervalKm = 500,
            lastServicedOdometerKm = 1000.0
        )
        assertEquals(200.0, chain.distanceSinceServiceKm(1200.0), 0.01)
        assertEquals(300.0, chain.remainingKm(1200.0), 0.01)
        assertFalse(chain.isDueSoon(1200.0))
        assertFalse(chain.isOverdue(1200.0))

        assertTrue(chain.isDueSoon(1450.0))
        assertFalse(chain.isOverdue(1450.0))

        assertTrue(chain.isOverdue(1520.0))
        assertEquals(1.0f, chain.progressFraction(1520.0), 0.001f)

        val phrase = com.example.data.audio.VoicePromptEngine.formatTurnPhrase(
            maneuver = ManeuverType.RIGHT,
            distanceMeters = 300.0,
            roadName = "MG Road",
            useImperialUnits = false,
            bucket = "300"
        )
        assertEquals("In 300 meters, turn right onto MG Road.", phrase)

        val arrivePhrase = com.example.data.audio.VoicePromptEngine.formatTurnPhrase(
            maneuver = ManeuverType.ARRIVE,
            distanceMeters = 0.0,
            roadName = "Home",
            useImperialUnits = false,
            bucket = "arrive"
        )
        assertEquals("You have arrived at Home.", arrivePhrase)
    }

    @Test
    fun bleConnectionStrategyEscalatesAcrossAttemptsAndDeviceTypes() {
        val attempt1Le = com.example.data.ble.BleConnectionSupport.chooseConnectStrategy(
            attemptNumber = 1,
            deviceType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE,
            autoConnectOnIgnition = false
        )
        assertFalse(attempt1Le.autoConnect)
        assertEquals(android.bluetooth.BluetoothDevice.TRANSPORT_LE, attempt1Le.transport)
        assertEquals("Direct", attempt1Le.modeLabel)

        val attempt2 = com.example.data.ble.BleConnectionSupport.chooseConnectStrategy(
            attemptNumber = 2,
            deviceType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE,
            autoConnectOnIgnition = false
        )
        assertTrue(attempt2.autoConnect)
        assertEquals(android.bluetooth.BluetoothDevice.TRANSPORT_LE, attempt2.transport)
        assertEquals("Auto-Sync", attempt2.modeLabel)

        val attempt3 = com.example.data.ble.BleConnectionSupport.chooseConnectStrategy(
            attemptNumber = 3,
            deviceType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE,
            autoConnectOnIgnition = false
        )
        assertFalse(attempt3.autoConnect)
        assertEquals(android.bluetooth.BluetoothDevice.TRANSPORT_AUTO, attempt3.transport)
        assertEquals("Dual-Fallback", attempt3.modeLabel)

        val dualAttempt1 = com.example.data.ble.BleConnectionSupport.chooseConnectStrategy(
            attemptNumber = 1,
            deviceType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_DUAL,
            autoConnectOnIgnition = false
        )
        // Always force TRANSPORT_LE on Attempt 1 even for Dual-Mode pods to avoid Android BR/EDR GATT 133 bug
        assertEquals(android.bluetooth.BluetoothDevice.TRANSPORT_LE, dualAttempt1.transport)

        val ignitionWait = com.example.data.ble.BleConnectionSupport.chooseConnectStrategy(
            attemptNumber = 1,
            deviceType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE,
            autoConnectOnIgnition = true
        )
        assertTrue(ignitionWait.autoConnect)
        assertEquals(0L, ignitionWait.timeoutMs)

        assertTrue(com.example.data.ble.BleConnectionSupport.isRetryableGattError(133))
        assertTrue(com.example.data.ble.BleConnectionSupport.isRetryableGattError(8))
        assertTrue(com.example.data.ble.BleConnectionSupport.isBondingRequiredError(5))
        assertTrue(com.example.data.ble.BleConnectionSupport.isBondingRequiredError(15))
        assertTrue(com.example.data.ble.BleConnectionSupport.isBondingRequiredError(137))
        assertFalse(com.example.data.ble.BleConnectionSupport.isBondingRequiredError(133))

        // Unbonded RE_DISP auto-PIN escalation checks
        assertTrue(
            com.example.data.ble.BleConnectionSupport.shouldAutoTriggerBond(
                status = 19,
                isBonded = false,
                isLikelyTripper = true,
                alreadyTriedBond = false
            )
        )
        assertFalse(
            com.example.data.ble.BleConnectionSupport.shouldAutoTriggerBond(
                status = 19,
                isBonded = true,
                isLikelyTripper = true,
                alreadyTriedBond = false
            )
        )
        assertFalse(
            com.example.data.ble.BleConnectionSupport.shouldAutoTriggerBond(
                status = 5,
                isBonded = false,
                isLikelyTripper = true,
                alreadyTriedBond = true
            )
        )

        // Classic SPP fallback checks
        assertTrue(
            com.example.data.ble.BleConnectionSupport.shouldTryClassicSppFallback(
                deviceType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_CLASSIC,
                isBonded = true,
                isLikelyTripper = false,
                hasSppUuid = false
            )
        )
        assertTrue(
            com.example.data.ble.BleConnectionSupport.shouldTryClassicSppFallback(
                deviceType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_DUAL,
                isBonded = true,
                isLikelyTripper = true,
                hasSppUuid = false
            )
        )
        assertFalse(
            com.example.data.ble.BleConnectionSupport.shouldTryClassicSppFallback(
                deviceType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE,
                isBonded = false,
                isLikelyTripper = true,
                hasSppUuid = false
            )
        )

        val report = com.example.data.ble.BleConnectionSupport.buildDiagnosticReport(
            com.example.domain.model.BleConnectionState(
                status = com.example.domain.model.BleConnectionStatus.ERROR,
                connectedDeviceName = "RE_DISP",
                connectedDeviceAddress = "AA:BB:CC:DD:EE:FF",
                lastGattErrorCode = 133,
                diagnosticLogs = listOf(
                    com.example.domain.model.BleDiagnosticEvent(message = "GATT state=0 status=133", isError = true)
                )
            )
        )
        assertTrue(report.contains("RE_DISP"))
        assertTrue(report.contains("Last GATT Error: 133"))
        assertTrue(report.contains("[ERR] GATT state=0 status=133"))

        assertEquals("Passkey entry", com.example.data.ble.BleConnectionSupport.formatPairingVariant(1))
        assertEquals("Passkey confirmation", com.example.data.ble.BleConnectionSupport.formatPairingVariant(2))
        assertTrue(
            com.example.data.ble.BleConnectionSupport.buildNoResponseHint(8, isBonded = false)
                .contains("kill switch", ignoreCase = true)
        )
        assertTrue(com.example.data.ble.BleConnectionSupport.isReDispName("RE_DISP"))
        assertTrue(com.example.data.ble.BleConnectionSupport.isReDispName("RE-DISP_123"))
        assertFalse(com.example.data.ble.BleConnectionSupport.isReDispName("Meteor 350"))
        assertTrue(
            com.example.data.ble.BleConnectionSupport.shouldUseAppLayerPinPairing(
                name = "Tripper Pod",
                isKnownReDispService = true
            )
        )
        assertFalse(
            com.example.data.ble.BleConnectionSupport.shouldUseAppLayerPinPairing(
                name = "Generic BLE UART",
                isKnownReDispService = false
            )
        )
        assertTrue(
            com.example.data.ble.BleConnectionSupport.buildNoResponseHint(19, isBonded = true)
                .contains("Unpair", ignoreCase = true)
        )

        assertEquals("BLE", com.example.data.ble.BleConnectionSupport.formatDeviceType(android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE))
        assertEquals("Dual", com.example.data.ble.BleConnectionSupport.formatDeviceType(android.bluetooth.BluetoothDevice.DEVICE_TYPE_DUAL))
        assertEquals("Classic", com.example.data.ble.BleConnectionSupport.formatDeviceType(android.bluetooth.BluetoothDevice.DEVICE_TYPE_CLASSIC))

        // Silent-bond fallback checks (prevents 45s hang on RE_DISP v12.10 when createBond gets no reply)
        assertFalse(
            com.example.data.ble.BleConnectionSupport.shouldFallbackFromSilentBond(
                bondState = android.bluetooth.BluetoothDevice.BOND_NONE,
                elapsedMs = 3_000L,
                pairingRequestReceived = false
            )
        )
        assertTrue(
            com.example.data.ble.BleConnectionSupport.shouldFallbackFromSilentBond(
                bondState = android.bluetooth.BluetoothDevice.BOND_NONE,
                elapsedMs = 6_000L,
                pairingRequestReceived = false
            )
        )
        assertFalse(
            com.example.data.ble.BleConnectionSupport.shouldFallbackFromSilentBond(
                bondState = android.bluetooth.BluetoothDevice.BOND_NONE,
                elapsedMs = 9_000L,
                pairingRequestReceived = true
            )
        )
        assertFalse(
            com.example.data.ble.BleConnectionSupport.shouldFallbackFromSilentBond(
                bondState = android.bluetooth.BluetoothDevice.BOND_BONDING,
                elapsedMs = 9_000L,
                pairingRequestReceived = false
            )
        )

        val scanMeta = com.example.data.ble.BleConnectionSupport.formatScanMetadata(
            name = "RE_DISP",
            address = "11:22:33:44:55:66",
            rssi = -54,
            deviceType = android.bluetooth.BluetoothDevice.DEVICE_TYPE_LE,
            isBonded = false,
            serviceUuids = listOf("0000ffe0-0000-1000-8000-00805f9b34fb"),
            manufacturerSummary = "0x004C:0102"
        )
        assertTrue(scanMeta.contains("RE_DISP"))
        assertTrue(scanMeta.contains("rssi=-54dBm"))
        assertTrue(scanMeta.contains("mfg=0x004C:0102"))

        val gattTableReport = com.example.data.ble.BleConnectionSupport.buildDiagnosticReport(
            com.example.domain.model.BleConnectionState(
                status = com.example.domain.model.BleConnectionStatus.CONNECTED,
                connectedDeviceName = "RE_DISP",
                discoveredCharacteristics = listOf(
                    com.example.domain.model.DiscoveredGattCharacteristic(
                        serviceUuid = "0000ffe0-0000-1000-8000-00805f9b34fb",
                        characteristicUuid = "0000ffe1-0000-1000-8000-00805f9b34fb",
                        canWrite = true,
                        canWriteNoResponse = true,
                        canNotify = true,
                        canRead = true,
                        isStandardSigService = false
                    )
                )
            )
        )
        assertTrue(gattTableReport.contains("--- GATT Table (1) ---"))
        assertTrue(gattTableReport.contains("[VENDOR] svc=0000ffe0-0000-1000-8000-00805f9b34fb"))

        // Phone-side GATT Server Current Time Service (0x1805 / 0x2A2B / 0x2A0F) encoding checks
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val cal = java.util.Calendar.getInstance(utc).apply {
            set(2026, java.util.Calendar.DECEMBER, 22, 14, 30, 45)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val ctBytes = com.example.data.ble.TripperGattServerManager.encodeCurrentTimeBytes(cal)
        assertEquals(10, ctBytes.size)
        val decodedYear = (ctBytes[0].toInt() and 0xFF) or ((ctBytes[1].toInt() and 0xFF) shl 8)
        assertEquals(2026, decodedYear)
        assertEquals(12, ctBytes[2].toInt() and 0xFF)
        assertEquals(22, ctBytes[3].toInt() and 0xFF)
        assertEquals(14, ctBytes[4].toInt() and 0xFF)
        assertEquals(30, ctBytes[5].toInt() and 0xFF)
        assertEquals(45, ctBytes[6].toInt() and 0xFF)
        assertEquals(2, ctBytes[7].toInt() and 0xFF) // Tuesday

        val ist = java.util.TimeZone.getTimeZone("Asia/Kolkata")
        val localInfo = com.example.data.ble.TripperGattServerManager.encodeLocalTimeInfoBytes(ist, cal.timeInMillis)
        assertEquals(2, localInfo.size)
        assertEquals(22, localInfo[0].toInt()) // +5:30 = 22 quarter-hours
        assertEquals(0, localInfo[1].toInt()) // no DST
    }

    @Test
    fun mtuChunkingAutoDuskClockFormatAndDeviceInfoWork() {
        val payload = ByteArray(47) { it.toByte() }
        val mtu23Chunks = com.example.data.ble.BleConnectionSupport.chunkPayloadForMtu(payload, maxChunkBytes = 20)
        assertEquals(3, mtu23Chunks.size)
        assertEquals(20, mtu23Chunks[0].size)
        assertEquals(20, mtu23Chunks[1].size)
        assertEquals(7, mtu23Chunks[2].size)
        assertEquals(47, mtu23Chunks.sumOf { it.size })

        val singleChunk = com.example.data.ble.BleConnectionSupport.chunkPayloadForMtu(payload, maxChunkBytes = 182)
        assertEquals(1, singleChunk.size)
        assertEquals(47, singleChunk[0].size)

        assertTrue(com.example.data.ble.BleConnectionSupport.chunkPayloadForMtu(ByteArray(0), 20).isEmpty())

        assertEquals(
            NightDisplayMode.DAYLIGHT,
            com.example.data.ble.BleConnectionSupport.resolveEffectiveNightMode(NightDisplayMode.AUTO_DUSK, 10)
        )
        assertEquals(
            NightDisplayMode.STEALTH_NIGHT,
            com.example.data.ble.BleConnectionSupport.resolveEffectiveNightMode(NightDisplayMode.AUTO_DUSK, 20)
        )
        assertEquals(
            NightDisplayMode.COCKPIT_DARK,
            com.example.data.ble.BleConnectionSupport.resolveEffectiveNightMode(NightDisplayMode.COCKPIT_DARK, 12)
        )

        assertEquals("00:05", com.example.data.ble.BleConnectionSupport.formatClockText(0, 5, use24Hour = true))
        assertEquals("12:05 AM", com.example.data.ble.BleConnectionSupport.formatClockText(0, 5, use24Hour = false))
        assertEquals("12:30 PM", com.example.data.ble.BleConnectionSupport.formatClockText(12, 30, use24Hour = false))
        assertEquals("2:05 PM", com.example.data.ble.BleConnectionSupport.formatClockText(14, 5, use24Hour = false))
        assertEquals("14:05", com.example.data.ble.BleConnectionSupport.formatClockText(14, 5, use24Hour = true))

        assertEquals(
            "12.10",
            com.example.data.ble.BleConnectionSupport.decodeDeviceInfoAscii(
                byteArrayOf('1'.code.toByte(), '2'.code.toByte(), '.'.code.toByte(), '1'.code.toByte(), '0'.code.toByte(), 0x00)
            )
        )
        assertEquals(null, com.example.data.ble.BleConnectionSupport.decodeDeviceInfoAscii(byteArrayOf(0x00, 0x01)))

        val frameWithFlags = TripperProtocolEncoder.encodeNavigationFrame(
            state = PodDisplayState(
                podMode = PodMode.NAVIGATION,
                isNavigating = true,
                primaryManeuver = ManeuverType.LEFT,
                distanceToTurnMeters = 150.0,
                roadName = "Ring Rd"
            ),
            useImperial = false,
            etaMode = EtaDisplayMode.TIME_AND_DISTANCE,
            nightMode = NightDisplayMode.STEALTH_NIGHT,
            isPhoneLowBattery = true,
            use24HourClock = false
        )
        val flagsByte = frameWithFlags[18].toInt() and 0xFF
        assertTrue((flagsByte and 0x20) != 0) // Phone low battery flag
        assertTrue((flagsByte and 0x40) != 0) // 12-hour clock flag
        assertEquals(TripperProtocolEncoder.computeCrc8(frameWithFlags, frameWithFlags.size - 1), frameWithFlags.last())
    }

    @Test
    fun reDispProtocolFramesCrc16AndParsingWork() {
        val proto = com.example.data.ble.TripperReDispProtocol
        fun toHexCompact(bytes: ByteArray): String = bytes.joinToString("") { "%02X".format(it) }

        // Standard CRC-16/CCITT-FALSE check vector: "123456789" -> 0x29B1
        assertEquals(0x29B1, proto.crc16CcittFalse("123456789".toByteArray(Charsets.US_ASCII)))

        // UUID matching (exact + prefix)
        assertTrue(proto.isReDispServiceUuid(proto.SERVICE_UUID))
        assertTrue(proto.isReDispServiceUuid("01ff0100-0000-0000-0000-000000000000"))
        assertFalse(proto.isReDispServiceUuid("0000ffe0-0000-1000-8000-00805f9b34fb"))
        assertTrue(proto.isReDispCharUuid(proto.CHARACTERISTIC_UUID))
        assertTrue(
            proto.isReDispCharUuid(
                java.util.UUID.fromString("01ff0101-ba5e-f4ee-5ca1-eb1e5e4b1ce0")
            )
        )

        // Exact cross-validated static packets from tripper_protocol.py
        val showPin = proto.encodeShowPinFrame()
        assertEquals("21010000000000000000000000000000000050A7", toHexCompact(showPin))
        assertTrue(proto.hasValidCrc(showPin))

        val close = proto.encodeCloseOrResumeFrame()
        assertEquals("2100000000000000000000000000000000004045", toHexCompact(close))
        assertTrue(proto.hasValidCrc(close))

        val pingFw = proto.encodePingFirmwareFrame()
        assertEquals("03000000000000000000000000000000000045D9", toHexCompact(pingFw))
        assertTrue(proto.hasValidCrc(pingFw))

        val pingWp = proto.encodePingWaypointFrame()
        assertEquals("300000000000000000000000000000000000428B", toHexCompact(pingWp))
        assertTrue(proto.hasValidCrc(pingWp))

        val stopNav = proto.encodeStopNavFrame()
        assertEquals("10111C00000100FF00000000000000000000F782", toHexCompact(stopNav))
        assertTrue(proto.hasValidCrc(stopNav))

        val navIdle = proto.encodeNavIdleFrame()
        assertEquals(20, navIdle.size)
        assertEquals(0x10, navIdle[0].toInt() and 0xFF)
        assertEquals(0x11, navIdle[1].toInt() and 0xFF)
        assertEquals(0x3C, navIdle[2].toInt() and 0xFF)
        assertTrue(proto.hasValidCrc(navIdle))

        val loading = proto.encodeLoadingScreenFrame(nightMode = true)
        assertEquals(0x1C, loading[2].toInt() and 0xFF)
        assertEquals(0x01, loading[6].toInt() and 0xFF)
        assertTrue(proto.hasValidCrc(loading))

        // Submit PIN (0x20 + ASCII digits '0'..'9') & invalid rejection
        assertEquals(null, proto.encodePinSubmitFrame("12"))
        val pinFrame = proto.encodePinSubmitFrame("123456")
        assertNotNull(pinFrame)
        assertEquals(20, pinFrame!!.size)
        assertEquals(0x20, pinFrame[0].toInt() and 0xFF)
        assertEquals(0x31, pinFrame[1].toInt() and 0xFF) // '1'
        assertEquals(0x32, pinFrame[2].toInt() and 0xFF) // '2'
        assertEquals(0x33, pinFrame[3].toInt() and 0xFF) // '3'
        assertEquals(0x34, pinFrame[4].toInt() and 0xFF) // '4'
        assertEquals(0x35, pinFrame[5].toInt() and 0xFF) // '5'
        assertEquals(0x36, pinFrame[6].toInt() and 0xFF) // '6'
        assertTrue(proto.hasValidCrc(pinFrame))

        // Set Time (0x50) — inverted format flag (0 = 24h, 1 = 12h)
        val time24 = proto.encodeSetTimeFrame(hour24 = 14, minute = 35, is24h = true)
        assertEquals(20, time24.size)
        assertEquals(0x50, time24[0].toInt() and 0xFF)
        assertEquals(14, time24[1].toInt() and 0xFF)
        assertEquals(35, time24[2].toInt() and 0xFF)
        assertEquals(0x00, time24[3].toInt() and 0xFF)
        assertTrue(proto.hasValidCrc(time24))

        val time12 = proto.encodeSetTimeFrame(hour24 = 14, minute = 35, is24h = false)
        assertEquals(0x01, time12[3].toInt() and 0xFF)
        assertTrue(proto.hasValidCrc(time12))

        // Distance encoding & approach intensity
        assertEquals(Triple(0x00.toByte(), 0xC8.toByte(), 0x01.toByte()), proto.encodeDistance(200))
        assertEquals(Triple(0x00.toByte(), 0x0F.toByte(), 0x02.toByte()), proto.encodeDistance(1500))
        assertEquals(Triple(0x00.toByte(), 0x64.toByte(), 0x02.toByte()), proto.encodeDistance(10000))
        assertEquals(0x50, proto.calcIntensity(10, nightMode = false))
        assertEquals(0x31, proto.calcIntensity(40, nightMode = true))
        assertEquals(0x00, proto.calcIntensity(120, nightMode = false))

        // Navigation Update (sendManeuverToTripper layout: maneuver byte at [2])
        val navFrame = proto.encodeNavFrame(
            state = PodDisplayState(
                podMode = PodMode.NAVIGATION,
                isNavigating = true,
                primaryManeuver = ManeuverType.RIGHT,
                nextManeuver = ManeuverType.ROUNDABOUT,
                roundaboutExit = 2,
                distanceToTurnMeters = 450.0,
                remainingDistanceMeters = 12_300.0,
                etaMinutes = 75
            ),
            useImperial = false,
            etaMode = EtaDisplayMode.TIME_AND_DISTANCE,
            nightMode = NightDisplayMode.DAYLIGHT
        )
        assertEquals(20, navFrame.size)
        assertEquals(0x10, navFrame[0].toInt() and 0xFF)
        assertEquals(0x11, navFrame[1].toInt() and 0xFF)
        assertEquals(0x20, navFrame[2].toInt() and 0xFF) // RIGHT
        assertEquals(0x01, navFrame[3].toInt() and 0xFF) // 450 = 0x01C2
        assertEquals(0xC2, navFrame[4].toInt() and 0xFF)
        assertEquals(0x01, navFrame[5].toInt() and 0xFF) // <1000m scale
        assertEquals(0x00, navFrame[6].toInt() and 0xFF) // >95m, day
        assertEquals(0x0C, navFrame[7].toInt() and 0xFF) // roundabout exit 2 = 0x0A + 2
        assertEquals(0xFF, navFrame[8].toInt() and 0xFF)
        assertEquals(0xFF, navFrame[9].toInt() and 0xFF)
        assertEquals(0x41, navFrame[10].toInt() and 0xFF) // ROAD_STREET
        assertEquals(1, navFrame[11].toInt() and 0xFF) // 75m = 1h 15m
        assertEquals(15, navFrame[12].toInt() and 0xFF)
        assertEquals(0x01, navFrame[13].toInt() and 0xFF)
        assertTrue(proto.hasValidCrc(navFrame))

        // Arrival time mode (24h and 12h PM +0x40 / AM +0x80)
        val arrPm12 = proto.encodeNavFrame(
            state = PodDisplayState(
                podMode = PodMode.NAVIGATION,
                isNavigating = true,
                primaryManeuver = ManeuverType.LEFT,
                nextManeuver = null,
                distanceToTurnMeters = 1500.0,
                etaMinutes = 20
            ),
            useImperial = false,
            etaMode = EtaDisplayMode.ARRIVAL_TIME_ONLY,
            nightMode = NightDisplayMode.DAYLIGHT,
            use24HourClock = false,
            arrivalHour24 = 15,
            arrivalMinute = 42
        )
        assertEquals(0x18, arrPm12[2].toInt() and 0xFF) // LEFT
        assertEquals(0x02, arrPm12[5].toInt() and 0xFF) // >=1000m scale
        assertEquals(0xFF, arrPm12[7].toInt() and 0xFF) // no next maneuver
        assertEquals(3 + 0x40, arrPm12[11].toInt() and 0xFF) // 3 PM
        assertEquals(42, arrPm12[12].toInt() and 0xFF)
        assertEquals(0x01, arrPm12[13].toInt() and 0xFF)
        assertTrue(proto.hasValidCrc(arrPm12))

        // Compass smali non-clockwise sector table
        val expectedSectors = listOf(0x10, 0x50, 0x20, 0x70, 0x40, 0x80, 0x30, 0x60)
        expectedSectors.forEachIndexed { idx, expected ->
            assertEquals(expected, proto.bearingToDirection(idx * 45f))
        }
        val compass = proto.encodeCompassFrame(bearingDegrees = 0f, nightMode = true)
        assertEquals(0x41, compass[2].toInt() and 0xFF)
        assertEquals(0x01, compass[6].toInt() and 0xFF)
        assertEquals(0x10, compass[14].toInt() and 0xFF)
        assertTrue(proto.hasValidCrc(compass))

        // Corrupted CRC rejected
        val corrupted = navFrame.copyOf()
        corrupted[19] = (corrupted[19].toInt() xor 0xFF).toByte()
        assertFalse(proto.hasValidCrc(corrupted))

        // Response parsing (all real opcodes)
        assertTrue(proto.parsePodResponse(byteArrayOf(0x02, 0x01)) is com.example.data.ble.TripperReDispProtocol.PodResponse.Nack)
        assertTrue(proto.parsePodResponse(byteArrayOf(0x10, 0x00)) is com.example.data.ble.TripperReDispProtocol.PodResponse.NavAck)
        assertTrue(proto.parsePodResponse(byteArrayOf(0x21, 0x01)) is com.example.data.ble.TripperReDispProtocol.PodResponse.SessionEvent)
        assertTrue(proto.parsePodResponse(byteArrayOf(0x50, 0x01)) is com.example.data.ble.TripperReDispProtocol.PodResponse.TimeAck)

        // OS_VERSION BCD nibbles (0x12 0x10 -> "12.10", 0x01 0x03 -> "1.3")
        val fw = proto.parsePodResponse(byteArrayOf(0x03, 0x12, 0x10, 0x00))
        assertTrue(fw is com.example.data.ble.TripperReDispProtocol.PodResponse.FirmwareInfo)
        assertEquals("12.10", (fw as com.example.data.ble.TripperReDispProtocol.PodResponse.FirmwareInfo).versionHint)
        val fw13 = proto.parsePodResponse(byteArrayOf(0x03, 0x01, 0x03))
        assertEquals("1.3", (fw13 as com.example.data.ble.TripperReDispProtocol.PodResponse.FirmwareInfo).versionHint)

        // AUTH accept & reject
        val authOk = proto.parsePodResponse(byteArrayOf(0x20, 0x01))
        assertTrue(authOk is com.example.data.ble.TripperReDispProtocol.PodResponse.Auth)
        assertTrue((authOk as com.example.data.ble.TripperReDispProtocol.PodResponse.Auth).accepted)
        val authFail = proto.parsePodResponse(byteArrayOf(0x20, 0x00))
        assertTrue(authFail is com.example.data.ble.TripperReDispProtocol.PodResponse.Auth)
        assertFalse((authFail as com.example.data.ble.TripperReDispProtocol.PodResponse.Auth).accepted)

        // SERIAL ASCII bytes 1..7
        val serial = proto.parsePodResponse(byteArrayOf(0x30, 'R'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte(), '2'.code.toByte(), 0x00, 0x00))
        assertTrue(serial is com.example.data.ble.TripperReDispProtocol.PodResponse.SerialInfo)
        assertEquals("RE12", (serial as com.example.data.ble.TripperReDispProtocol.PodResponse.SerialInfo).serial)

        // Call-icon keepalive (0x40 0x05)
        val callKeepalive = proto.encodeCallIconKeepaliveFrame()
        assertEquals(20, callKeepalive.size)
        assertEquals(0x40, callKeepalive[0].toInt() and 0xFF)
        assertEquals(0x05, callKeepalive[1].toInt() and 0xFF)
        assertTrue(proto.hasValidCrc(callKeepalive))
        assertEquals(toHexCompact(callKeepalive), toHexCompact(proto.encodeCallerAlertFrame("Amit Sharma", isActive = true)))
        assertEquals(toHexCompact(stopNav), toHexCompact(proto.encodeCallerAlertFrame("Amit Sharma", isActive = false)))
    }

    @Test
    fun notificationListenerParsesExternalNavUpdates() {
        val svc = com.example.service.TripperBridgeNotificationService
        val update = svc.parseExternalNavText(
            source = com.example.domain.model.ExternalNavSource.GOOGLE_MAPS,
            title = "350 m · Turn right onto MG Road",
            text = "Keep right toward Indiranagar",
            subText = "18 min · 6.4 km"
        )
        assertNotNull(update)
        assertEquals(ManeuverType.RIGHT, update!!.maneuver)
        assertEquals(350.0, update.distanceMeters, 0.5)
        assertEquals(18, update.etaMinutes)
        assertEquals(6400.0, update.remainingDistanceMeters, 1.0)

        assertEquals(
            com.example.domain.model.ExternalNavSource.WAZE,
            svc.matchExternalNavSource("com.waze")
        )
        assertEquals(95, svc.parseEtaMinutes("1 h 35 min"))
        assertEquals(null, svc.parseExternalNavText(
            com.example.domain.model.ExternalNavSource.GOOGLE_MAPS,
            title = "Review this place",
            text = "Share a photo",
            subText = ""
        ))
    }
}
