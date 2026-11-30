package com.example.domain.model

enum class BleConnectionStatus {
    BLUETOOTH_UNAVAILABLE,
    BLUETOOTH_DISABLED,
    PERMISSION_REQUIRED,
    DISCONNECTED,
    SCANNING,
    WAITING_FOR_BIKE,
    CONNECTING,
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
    val lastSeenMs: Long = System.currentTimeMillis()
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
    val packetsTransmitted: Int = 0,
    val lastSyncTimestampMs: Long = 0L,
    val statusMessage: String = "No Tripper Pod connected",
    val isAutoReconnectArmed: Boolean = false,
    val discoveredDevices: List<ScannedPodDevice> = emptyList(),
    val packetHistory: List<BlePacketLog> = emptyList()
) {
    val isConnected: Boolean get() = status == BleConnectionStatus.CONNECTED
    val isScanning: Boolean get() = status == BleConnectionStatus.SCANNING
    val isWaitingForBike: Boolean get() = status == BleConnectionStatus.WAITING_FOR_BIKE
    val isLowBattery: Boolean get() = podBatteryPercent != null && podBatteryPercent <= 20
}

enum class PodDialTheme(val displayName: String) {
    HERITAGE_BRASS("Heritage Brass"),
    CLASSIC_OBSIDIAN("Obsidian Chrome"),
    NIGHT_CRIMSON("Night Crimson")
}

enum class ClockTheme(val displayName: String, val bleThemeId: Byte) {
    HERITAGE_ANALOG("Heritage Analog", 0x01),
    DIGITAL_CHRONO("Digital Chrono", 0x02),
    MINIMALIST_AVIATOR("Aviator Dial", 0x03),
    STEALTH_NIGHT("Stealth Night", 0x04)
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
    val showSpeedLimit: Boolean = true,
    val showCallOverlay: Boolean = true,
    val showMusicControls: Boolean = true,
    val externalBridgeEnabled: Boolean = true,
    val savedPodAddress: String = "",
    val savedPodName: String = "",
    val customServiceUuid: String = "",
    val customTxCharacteristicUuid: String = "",
    val autoReroute: Boolean = true,
    val syncClockWhenIdle: Boolean = true,
    val keepScreenOn: Boolean = true,
    val showAllBleDevices: Boolean = false,
    val recentDestinations: List<SavedDestination> = emptyList()
)
