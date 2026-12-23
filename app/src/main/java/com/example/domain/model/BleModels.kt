package com.example.domain.model

enum class BleConnectionStatus {
    BLUETOOTH_UNAVAILABLE,
    BLUETOOTH_DISABLED,
    PERMISSION_REQUIRED,
    DISCONNECTED,
    SCANNING,
    WAITING_FOR_BIKE,
    CONNECTING,
    BONDING,
    DISCOVERING_SERVICES,
    CONNECTED,
    ERROR
}

data class ScannedPodDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val isLikelyTripper: Boolean,
    val advertisedServiceUuids: List<String> = emptyList(),
    val isBonded: Boolean = false,
    val isSystemConnected: Boolean = false,
    val deviceTypeLabel: String = "BLE",
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class DiscoveredGattCharacteristic(
    val serviceUuid: String,
    val characteristicUuid: String,
    val canWrite: Boolean,
    val canWriteNoResponse: Boolean,
    val canNotify: Boolean,
    val canRead: Boolean,
    val isStandardSigService: Boolean
) {
    val isWritable: Boolean get() = canWrite || canWriteNoResponse
}

data class BleDiagnosticEvent(
    val timestampMs: Long = System.currentTimeMillis(),
    val message: String,
    val isError: Boolean = false
)

data class BlePacketLog(
    val id: Long,
    val timestampMs: Long,
    val label: String,
    val hexPayload: String,
    val byteCount: Int,
    val deliveredOverBle: Boolean
)

data class BleConnectionState(
    val status: BleConnectionStatus = BleConnectionStatus.DISCONNECTED,
    val connectedDeviceName: String? = null,
    val connectedDeviceAddress: String? = null,
    val rssiDbm: Int? = null,
    val negotiatedMtu: Int = 23,
    val activeServiceUuid: String? = null,
    val activeCharacteristicUuid: String? = null,
    val podBatteryPercent: Int? = null,
    val isPodBatteryCharging: Boolean = false,
    val podVoltageMv: Int? = null,
    val batterySourceLabel: String = "",
    val batteryLastUpdatedMs: Long = 0L,
    val isBatteryServiceSupported: Boolean = false,
    val podFirmwareRevision: String? = null,
    val podManufacturer: String? = null,
    val podModelNumber: String? = null,
    val isReDispProtocol: Boolean = false,
    val awaitingPodPin: Boolean = false,
    val lastPodAckHex: String? = null,
    val packetsTransmitted: Int = 0,
    val lastSyncTimestampMs: Long = 0L,
    val statusMessage: String = "No Tripper Pod connected",
    val isAutoReconnectArmed: Boolean = false,
    val connectionAttempt: Int = 0,
    val lastGattErrorCode: Int? = null,
    val bondStateLabel: String = "Not Paired",
    val bondedDevices: List<ScannedPodDevice> = emptyList(),
    val discoveredDevices: List<ScannedPodDevice> = emptyList(),
    val discoveredCharacteristics: List<DiscoveredGattCharacteristic> = emptyList(),
    val diagnosticLogs: List<BleDiagnosticEvent> = emptyList(),
    val packetHistory: List<BlePacketLog> = emptyList()
) {
    val isConnected: Boolean get() = status == BleConnectionStatus.CONNECTED
    val isScanning: Boolean get() = status == BleConnectionStatus.SCANNING
    val isConnectingOrSyncing: Boolean
        get() = status == BleConnectionStatus.CONNECTING ||
            status == BleConnectionStatus.BONDING ||
            status == BleConnectionStatus.DISCOVERING_SERVICES
    val isWaitingForBike: Boolean get() = status == BleConnectionStatus.WAITING_FOR_BIKE
    val isLowBattery: Boolean get() = podBatteryPercent != null && podBatteryPercent <= 20
}

enum class PodDialTheme(val displayName: String, val previewHex: Long) {
    HERITAGE_BRASS("Heritage Brass", 0xFFF29F3D),
    CLASSIC_OBSIDIAN("Obsidian Chrome", 0xFFD5DCE6),
    NIGHT_CRIMSON("Night Crimson", 0xFFE54D42),
    HIMALAYAN_SLATE("Himalayan Slate", 0xFF4FD1E8),
    INTERCEPTOR_GOLD("Interceptor Gold", 0xFFF7C948),
    HUNTER_NEON("Hunter Neon", 0xFF6EEB83),
    DESERT_SAND("Desert Storm", 0xFFE6A15C),
    BRITISH_RACING("Racing Green", 0xFF2D7A4F)
}

enum class ClockTheme(val displayName: String, val bleThemeId: Byte) {
    HERITAGE_ANALOG("Heritage Analog", 0x01),
    DIGITAL_CHRONO("Digital Chrono", 0x02),
    MINIMALIST_AVIATOR("Aviator Dial", 0x03),
    STEALTH_NIGHT("Stealth Night", 0x04),
    TACHOMETER_SPORT("Tach Sport", 0x05),
    CLASSIC_ROMAN("Royal Roman", 0x06),
    TOURING_TELEMETRY("Touring HUD", 0x07)
}

enum class EtaDisplayMode(val displayName: String, val bleModeId: Byte) {
    TIME_AND_DISTANCE("Time + Distance", 0x01),
    ARRIVAL_AND_DISTANCE("Arrival + Dist", 0x02),
    TIME_ONLY("Time Only", 0x03),
    DISTANCE_ONLY("Distance Only", 0x04),
    ARRIVAL_TIME_ONLY("Arrival Clock", 0x05)
}

enum class NightDisplayMode(val displayName: String, val bleModeId: Byte) {
    COCKPIT_DARK("Cockpit Dark", 0x01),
    STEALTH_NIGHT("Stealth Night", 0x02),
    DAYLIGHT("Daylight", 0x03),
    AUTO_DUSK("Auto Dusk", 0x04)
}

data class SavedDestination(
    val name: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double
)

data class TripperPreferences(
    val useImperialUnits: Boolean = false,
    val dialTheme: PodDialTheme = PodDialTheme.HERITAGE_BRASS,
    val clockTheme: ClockTheme = ClockTheme.HERITAGE_ANALOG,
    val etaDisplayMode: EtaDisplayMode = EtaDisplayMode.TIME_AND_DISTANCE,
    val nightDisplayMode: NightDisplayMode = NightDisplayMode.COCKPIT_DARK,
    val autoReconnectOnIgnition: Boolean = true,
    val autoRecordTripOnPodConnect: Boolean = true,
    val voicePromptsEnabled: Boolean = true,
    val showSpeedLimit: Boolean = true,
    val speedAlertEnabled: Boolean = true,
    val speedAlertToleranceKph: Int = 3,
    val showCallOverlay: Boolean = true,
    val showMusicControls: Boolean = true,
    val externalBridgeEnabled: Boolean = true,
    val savedPodAddress: String = "",
    val savedPodName: String = "",
    val customServiceUuid: String = "",
    val customTxCharacteristicUuid: String = "",
    val autoReroute: Boolean = true,
    val syncClockWhenIdle: Boolean = true,
    val use24HourClock: Boolean = true,
    val lowBatteryAlertThresholdPct: Int = 20,
    val keepScreenOn: Boolean = true,
    val showAllBleDevices: Boolean = false,
    val githubUpdateRepo: String = "",
    val autoCheckUpdatesOnLaunch: Boolean = true,
    val includePrereleaseUpdates: Boolean = false,
    val skippedUpdateTag: String = "",
    val bikeBaseOdometerKm: Double = 0.0,
    val savedPlaces: List<SavedPlace> = emptyList(),
    val maintenanceTasks: List<MaintenanceTask> = defaultMaintenanceTasks(),
    val recentDestinations: List<SavedDestination> = emptyList()
)
