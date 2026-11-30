package com.example.data.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.domain.model.BleConnectionState
import com.example.domain.model.BleConnectionStatus
import com.example.domain.model.BlePacketLog
import com.example.domain.model.ClockTheme
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDisplayState
import com.example.domain.model.ScannedPodDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Real Android BLE GATT Scanner, Connector & Automatic Ignition-On Reconnector
 * for Royal Enfield Tripper Pod hardware.
 */
class TripperBleManager(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _state = MutableStateFlow(BleConnectionState())
    val state: StateFlow<BleConnectionState> = _state.asStateFlow()

    private var activeGatt: BluetoothGatt? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    private var batteryCharacteristic: BluetoothGattCharacteristic? = null
    private var telemetryNotifyCharacteristic: BluetoothGattCharacteristic? = null
    private var scanTimeoutJob: Job? = null
    private var rssiPollJob: Job? = null
    private var batteryPollJob: Job? = null
    private var autoReconnectJob: Job? = null

    private var customServiceUuid: UUID? = null
    private var customTxCharUuid: UUID? = null
    private var showAllDevices: Boolean = false

    private var autoReconnectEnabled: Boolean = true
    private var savedAddress: String = ""
    private var savedName: String = ""
    private var userManuallyDisconnected: Boolean = false

    private val discoveredMap = LinkedHashMap<String, ScannedPodDevice>()
    private val packetIdGen = AtomicLong(1L)

    companion object {
        private const val SCAN_WINDOW_MS = 18_000L
        private const val REQUESTED_MTU = 185
        private const val MAX_LOG_ENTRIES = 30

        private val TRIPPER_NAME_HINTS = listOf(
            "tripper", "royal", "enfield", "re_", "re-", "meteor",
            "himalayan", "classic", "hunter", "interceptor", "super meteor",
            "pod", "nav", "uart", "bt_tripper"
        )
    }

    private val btStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_ON) {
                    refreshAdapterStatus()
                    if (autoReconnectEnabled && savedAddress.isNotBlank() && !userManuallyDisconnected) {
                        armAutoReconnectForIgnition()
                    }
                } else if (state == BluetoothAdapter.STATE_OFF) {
                    disconnectInternal(updateState = true, keepAutoReconnect = true)
                    refreshAdapterStatus()
                }
            }
        }
    }

    init {
        try {
            val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
            ContextCompat.registerReceiver(
                appContext,
                btStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (_: Exception) {
        }
        refreshAdapterStatus()
    }

    fun configureAutoReconnect(enabled: Boolean, podAddress: String, podName: String) {
        autoReconnectEnabled = enabled
        savedAddress = podAddress
        savedName = podName
        _state.update { it.copy(isAutoReconnectArmed = enabled && podAddress.isNotBlank()) }

        if (enabled && podAddress.isNotBlank() && !userManuallyDisconnected &&
            !_state.value.isConnected &&
            _state.value.status != BleConnectionStatus.CONNECTING &&
            _state.value.status != BleConnectionStatus.SCANNING &&
            hasBleScanPermissions() && isBluetoothEnabled()
        ) {
            armAutoReconnectForIgnition()
        } else if (!enabled && _state.value.isWaitingForBike) {
            autoReconnectJob?.cancel()
            disconnectInternal(updateState = true, keepAutoReconnect = false)
        }
    }

    fun updateCustomUuids(serviceUuidRaw: String, txCharUuidRaw: String) {
        customServiceUuid = TripperProtocolEncoder.parseUuidOrNull(serviceUuidRaw)
        customTxCharUuid = TripperProtocolEncoder.parseUuidOrNull(txCharUuidRaw)
    }

    fun setShowAllDevices(showAll: Boolean) {
        showAllDevices = showAll
        publishDiscoveredDevices()
    }

    fun hasBleScanPermissions(): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) ==
                    PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            }
            else -> {
                // Android 8.0 - 9.0 (API 26-28) allows either Fine or Coarse location for BLE scanning
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
    }

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    fun refreshAdapterStatus() {
        val adapter = bluetoothAdapter
        val current = _state.value
        if (current.isConnected || current.status == BleConnectionStatus.CONNECTING) return

        when {
            adapter == null -> {
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.BLUETOOTH_UNAVAILABLE,
                        statusMessage = "Bluetooth LE hardware not detected on this device"
                    )
                }
            }
            !hasBleScanPermissions() -> {
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.PERMISSION_REQUIRED,
                        statusMessage = "Grant Nearby Devices permission to scan for your Tripper Pod"
                    )
                }
            }
            !adapter.isEnabled -> {
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.BLUETOOTH_DISABLED,
                        statusMessage = "Turn on Bluetooth to pair with your Tripper Pod"
                    )
                }
            }
            else -> {
                if (current.status != BleConnectionStatus.SCANNING &&
                    current.status != BleConnectionStatus.WAITING_FOR_BIKE
                ) {
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.DISCONNECTED,
                            statusMessage = "Ready to scan for Royal Enfield Tripper Pod"
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        val adapter = bluetoothAdapter
        if (adapter == null || !hasBleScanPermissions() || !adapter.isEnabled) {
            refreshAdapterStatus()
            return
        }

        val scanner: BluetoothLeScanner? = adapter.bluetoothLeScanner
        if (scanner == null) {
            _state.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "BLE scanner unavailable"
                )
            }
            return
        }

        autoReconnectJob?.cancel()
        stopScanInternal(updateState = false)
        discoveredMap.clear()

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner.startScan(null, settings, leScanCallback)
            _state.update {
                it.copy(
                    status = BleConnectionStatus.SCANNING,
                    statusMessage = "Scanning nearby Bluetooth LE pods…",
                    discoveredDevices = emptyList()
                )
            }
            scanTimeoutJob = scope.launch {
                delay(SCAN_WINDOW_MS)
                stopScan()
            }
        } catch (e: SecurityException) {
            _state.update {
                it.copy(
                    status = BleConnectionStatus.PERMISSION_REQUIRED,
                    statusMessage = "Bluetooth permission denied"
                )
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "BLE scan error: ${e.localizedMessage ?: "Unknown"}"
                )
            }
        }
    }

    fun stopScan() {
        stopScanInternal(updateState = true)
    }

    @SuppressLint("MissingPermission")
    private fun stopScanInternal(updateState: Boolean) {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        if (hasBleScanPermissions()) {
            try {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(leScanCallback)
            } catch (_: Exception) {
            }
        }
        if (updateState && _state.value.status == BleConnectionStatus.SCANNING) {
            val found = _state.value.discoveredDevices.size
            _state.update {
                it.copy(
                    status = BleConnectionStatus.DISCONNECTED,
                    statusMessage = if (found > 0) {
                        "Scan complete — $found BLE device(s) found"
                    } else {
                        "No Tripper Pod found nearby. Turn bike ignition ON and retry."
                    }
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(
        address: String,
        fallbackName: String = "Tripper Pod",
        autoConnectOnIgnition: Boolean = false
    ) {
        val adapter = bluetoothAdapter
        if (adapter == null || !hasBleScanPermissions() || !adapter.isEnabled) {
            refreshAdapterStatus()
            return
        }

        userManuallyDisconnected = false
        autoReconnectJob?.cancel()
        stopScanInternal(updateState = false)
        disconnectInternal(updateState = false, keepAutoReconnect = false)

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(address)
        } catch (_: IllegalArgumentException) {
            _state.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "Invalid Bluetooth MAC address: $address"
                )
            }
            return
        }

        val resolvedName = try {
            device.name?.takeIf { it.isNotBlank() } ?: fallbackName
        } catch (_: SecurityException) {
            fallbackName
        }

        _state.update {
            it.copy(
                status = if (autoConnectOnIgnition) BleConnectionStatus.WAITING_FOR_BIKE else BleConnectionStatus.CONNECTING,
                connectedDeviceName = resolvedName,
                connectedDeviceAddress = address,
                statusMessage = if (autoConnectOnIgnition) {
                    "Listening for $resolvedName — auto-connects when bike ignition turns ON"
                } else {
                    "Connecting to $resolvedName…"
                }
            )
        }

        try {
            activeGatt = device.connectGatt(
                appContext,
                autoConnectOnIgnition,
                gattCallback,
                BluetoothDevice.TRANSPORT_LE
            )
        } catch (_: SecurityException) {
            _state.update {
                it.copy(
                    status = BleConnectionStatus.PERMISSION_REQUIRED,
                    statusMessage = "Bluetooth Connect permission required"
                )
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "Connection failed: ${e.localizedMessage ?: "GATT error"}"
                )
            }
        }
    }

    /**
     * Arms Android BLE autoConnect=true on the saved Tripper Pod MAC address so the OS
     * seamlessly reconnects the instant the Royal Enfield ignition turns on and the Pod advertises.
     */
    fun armAutoReconnectForIgnition() {
        val addr = savedAddress
        if (!autoReconnectEnabled || addr.isBlank() || userManuallyDisconnected) return
        if (!hasBleScanPermissions() || !isBluetoothEnabled()) return
        if (_state.value.isConnected || _state.value.isWaitingForBike) return

        autoReconnectJob?.cancel()
        autoReconnectJob = scope.launch {
            delay(800L)
            connectToDevice(
                address = addr,
                fallbackName = savedName.ifBlank { "Tripper Pod" },
                autoConnectOnIgnition = true
            )
        }
    }

    fun disconnect() {
        userManuallyDisconnected = true
        autoReconnectJob?.cancel()
        disconnectInternal(updateState = true, keepAutoReconnect = false)
    }

    @SuppressLint("MissingPermission")
    private fun disconnectInternal(updateState: Boolean, keepAutoReconnect: Boolean) {
        rssiPollJob?.cancel()
        rssiPollJob = null
        batteryPollJob?.cancel()
        batteryPollJob = null
        txCharacteristic = null
        batteryCharacteristic = null
        telemetryNotifyCharacteristic = null
        val gatt = activeGatt
        activeGatt = null
        if (gatt != null && hasBleScanPermissions()) {
            try {
                gatt.disconnect()
                gatt.close()
            } catch (_: Exception) {
            }
        }
        if (updateState) {
            _state.update {
                it.copy(
                    status = BleConnectionStatus.DISCONNECTED,
                    connectedDeviceName = null,
                    connectedDeviceAddress = null,
                    rssiDbm = null,
                    podBatteryPercent = null,
                    isPodBatteryCharging = false,
                    podVoltageMv = null,
                    batterySourceLabel = "",
                    isBatteryServiceSupported = false,
                    activeServiceUuid = null,
                    activeCharacteristicUuid = null,
                    statusMessage = if (keepAutoReconnect) {
                        "Pod link paused — waiting for bike ignition"
                    } else {
                        "Disconnected from Tripper Pod"
                    }
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPodBattery(): Boolean {
        val gatt = activeGatt ?: return false
        val batChar = batteryCharacteristic ?: return false
        if (!_state.value.isConnected || !hasBleScanPermissions()) return false
        return try {
            gatt.readCharacteristic(batChar)
        } catch (_: Exception) {
            false
        }
    }

    fun sendNavigationFrame(
        displayState: PodDisplayState,
        useImperial: Boolean,
        etaMode: EtaDisplayMode,
        nightMode: NightDisplayMode
    ): Boolean {
        val maxPayload = (_state.value.negotiatedMtu - 3).coerceIn(20, 128)
        val payload = TripperProtocolEncoder.encodeNavigationFrame(
            displayState, useImperial, etaMode, nightMode, maxPayload
        )
        val label = "NAV · ${displayState.primaryManeuver.shortLabel} (${displayState.distanceToTurnMeters.toInt()}m)"
        return writeFrame(payload, label)
    }

    fun sendCompassFrame(
        azimuthDegrees: Float,
        cardinal: String,
        targetBearingDegrees: Float?,
        speedLimitKph: Int?,
        nightMode: NightDisplayMode
    ): Boolean {
        val payload = TripperProtocolEncoder.encodeCompassFrame(
            azimuthDegrees, targetBearingDegrees, speedLimitKph, nightMode
        )
        return writeFrame(payload, "COMPASS · ${azimuthDegrees.toInt()}° $cardinal")
    }

    fun sendClockFrame(
        hour24: Int,
        minute: Int,
        second: Int,
        clockTheme: ClockTheme,
        nightMode: NightDisplayMode
    ): Boolean {
        val payload = TripperProtocolEncoder.encodeClockFrame(hour24, minute, second, clockTheme, nightMode)
        return writeFrame(payload, "CLOCK · %02d:%02d (${clockTheme.displayName})".format(hour24, minute))
    }

    fun sendThemeConfigFrame(
        clockTheme: ClockTheme,
        nightMode: NightDisplayMode,
        etaMode: EtaDisplayMode
    ): Boolean {
        val payload = TripperProtocolEncoder.encodeThemeConfigFrame(clockTheme, nightMode, etaMode)
        return writeFrame(payload, "THEME · ${nightMode.displayName} / ${clockTheme.displayName}")
    }

    fun sendCallAlertFrame(callerName: String, isActive: Boolean): Boolean {
        val payload = TripperProtocolEncoder.encodeCallAlertFrame(callerName, isActive)
        val label = if (isActive) "CALL HUD · $callerName" else "CALL HUD · Cleared"
        return writeFrame(payload, label)
    }

    fun sendClearFrame(): Boolean {
        val payload = TripperProtocolEncoder.encodeClearFrame()
        return writeFrame(payload, "STANDBY · Clear Nav")
    }

    @SuppressLint("MissingPermission")
    private fun writeFrame(payload: ByteArray, label: String): Boolean {
        val gatt = activeGatt
        val char = txCharacteristic
        val delivered: Boolean = if (gatt != null && char != null && _state.value.isConnected && hasBleScanPermissions()) {
            try {
                val supportsNoResp =
                    (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                val writeType = if (supportsNoResp) {
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                } else {
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(char, payload, writeType) == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    char.writeType = writeType
                    @Suppress("DEPRECATION")
                    char.value = payload
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(char)
                }
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }

        val now = System.currentTimeMillis()
        val entry = BlePacketLog(
            id = packetIdGen.getAndIncrement(),
            timestampMs = now,
            label = label,
            hexPayload = TripperProtocolEncoder.toHexString(payload),
            byteCount = payload.size,
            deliveredOverBle = delivered
        )

        _state.update { prev ->
            prev.copy(
                packetsTransmitted = if (delivered) prev.packetsTransmitted + 1 else prev.packetsTransmitted,
                lastSyncTimestampMs = if (delivered) now else prev.lastSyncTimestampMs,
                packetHistory = (listOf(entry) + prev.packetHistory).take(MAX_LOG_ENTRIES)
            )
        }
        return delivered
    }

    private val leScanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            val name = result.scanRecord?.deviceName
                ?: try { device.name } catch (_: SecurityException) { null }
                ?: ""

            val serviceUuids = result.scanRecord?.serviceUuids
                ?.map { it.uuid.toString().lowercase() }
                .orEmpty()

            val isLikelyTripper = isLikelyTripperDevice(name, serviceUuids)
            if (!showAllDevices && name.isBlank() && !isLikelyTripper) return

            val entry = ScannedPodDevice(
                name = name.ifBlank { "Unnamed BLE Device" },
                address = address,
                rssi = result.rssi,
                isLikelyTripper = isLikelyTripper,
                advertisedServiceUuids = serviceUuids,
                lastSeenMs = System.currentTimeMillis()
            )
            discoveredMap[address] = entry
            publishDiscoveredDevices()
        }

        override fun onScanFailed(errorCode: Int) {
            _state.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "BLE scan failed (code $errorCode)"
                )
            }
        }
    }

    private fun isLikelyTripperDevice(name: String, advertisedUuids: List<String>): Boolean {
        val lower = name.lowercase()
        if (TRIPPER_NAME_HINTS.any { lower.contains(it) }) return true
        val targetUuids = buildSet {
            add(TripperProtocolEncoder.RE_TRIPPER_SERVICE_UUID.toString().lowercase())
            add(TripperProtocolEncoder.NORDIC_UART_SERVICE_UUID.toString().lowercase())
            customServiceUuid?.let { add(it.toString().lowercase()) }
        }
        return advertisedUuids.any { it in targetUuids }
    }

    private fun publishDiscoveredDevices() {
        val sorted = discoveredMap.values
            .filter { showAllDevices || it.isLikelyTripper || it.name != "Unnamed BLE Device" }
            .sortedWith(compareByDescending<ScannedPodDevice> { it.isLikelyTripper }.thenByDescending { it.rssi })
        _state.update { it.copy(discoveredDevices = sorted) }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.DISCOVERING_SERVICES,
                        statusMessage = "Bike ignition detected — syncing Tripper GATT services…"
                    )
                }
                try {
                    gatt.requestMtu(REQUESTED_MTU)
                    gatt.discoverServices()
                } catch (_: Exception) {
                }
                return
            }

            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val shouldAutoReconnect = autoReconnectEnabled && savedAddress.isNotBlank() && !userManuallyDisconnected
                disconnectInternal(updateState = true, keepAutoReconnect = shouldAutoReconnect)
                if (shouldAutoReconnect) {
                    armAutoReconnectForIgnition()
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                _state.update { it.copy(negotiatedMtu = mtu) }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.ERROR,
                        statusMessage = "GATT service discovery failed ($status)"
                    )
                }
                return
            }

            val resolvedChar = resolveTxCharacteristic(gatt)
            if (resolvedChar == null) {
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.ERROR,
                        statusMessage = "Connected, but no writable GATT characteristic found on device."
                    )
                }
                return
            }

            txCharacteristic = resolvedChar
            batteryCharacteristic = gatt.getService(TripperProtocolEncoder.BATTERY_SERVICE_UUID)
                ?.getCharacteristic(TripperProtocolEncoder.BATTERY_LEVEL_CHAR_UUID)
            telemetryNotifyCharacteristic = resolveTelemetryNotifyCharacteristic(gatt)

            _state.update {
                it.copy(
                    status = BleConnectionStatus.CONNECTED,
                    activeServiceUuid = resolvedChar.service.uuid.toString(),
                    activeCharacteristicUuid = resolvedChar.uuid.toString(),
                    isBatteryServiceSupported = batteryCharacteristic != null || telemetryNotifyCharacteristic != null,
                    statusMessage = "Synced with ${it.connectedDeviceName ?: "Tripper Pod"}"
                )
            }
            initializeBatteryMonitoring(gatt)
            startRssiPolling(gatt)
        }

        // Modern Android 13+ (API 33+) characteristic read callback
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                handleIncomingCharacteristicBytes(characteristic.uuid, value)
            }
        }

        // Legacy Android 8–12 (API 26–32) characteristic read callback
        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && status == BluetoothGatt.GATT_SUCCESS) {
                characteristic.value?.let { handleIncomingCharacteristicBytes(characteristic.uuid, it) }
            }
        }

        // Modern Android 13+ (API 33+) characteristic notification callback
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingCharacteristicBytes(characteristic.uuid, value)
        }

        // Legacy Android 8–12 (API 26–32) characteristic notification callback
        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                characteristic.value?.let { handleIncomingCharacteristicBytes(characteristic.uuid, it) }
            }
        }

        override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                _state.update { it.copy(rssiDbm = rssi) }
            }
        }
    }

    private fun handleIncomingCharacteristicBytes(uuid: UUID, value: ByteArray) {
        val reading = when (uuid) {
            TripperProtocolEncoder.BATTERY_LEVEL_CHAR_UUID ->
                TripperProtocolEncoder.parseBatteryServiceValue(value)
            else ->
                TripperProtocolEncoder.parseCustomBatteryTelemetry(value)
        } ?: return

        val now = System.currentTimeMillis()
        _state.update { prev ->
            prev.copy(
                podBatteryPercent = reading.percent,
                isPodBatteryCharging = reading.isCharging,
                podVoltageMv = reading.voltageMv ?: prev.podVoltageMv,
                batterySourceLabel = reading.sourceLabel,
                batteryLastUpdatedMs = now,
                isBatteryServiceSupported = true
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun initializeBatteryMonitoring(gatt: BluetoothGatt) {
        batteryPollJob?.cancel()
        batteryPollJob = scope.launch {
            val batChar = batteryCharacteristic
            if (batChar != null && hasBleScanPermissions()) {
                // Enable real-time Battery Level notifications if supported by the Pod
                if ((batChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                    enableNotifications(gatt, batChar)
                    delay(350L)
                }
                // Perform immediate initial read of the battery percentage
                try {
                    gatt.readCharacteristic(batChar)
                } catch (_: Exception) {
                }
            }

            // Also subscribe to custom UART telemetry notifications (for pods reporting voltage/battery via UART)
            val telemetryChar = telemetryNotifyCharacteristic
            if (telemetryChar != null && telemetryChar != batChar && hasBleScanPermissions()) {
                delay(350L)
                enableNotifications(gatt, telemetryChar)
            }

            // Periodic 60-second safety poll for BLE pods that only expose Read (not Notify) on BAS
            while (_state.value.isConnected && batChar != null) {
                delay(60_000L)
                if (_state.value.isConnected && hasBleScanPermissions()) {
                    try {
                        gatt.readCharacteristic(batChar)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableNotifications(gatt: BluetoothGatt, char: BluetoothGattCharacteristic) {
        try {
            gatt.setCharacteristicNotification(char, true)
            val cccd = char.getDescriptor(TripperProtocolEncoder.CCCD_UUID) ?: return
            val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(cccd, value)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(cccd)
            }
        } catch (_: Exception) {
        }
    }

    private fun resolveTelemetryNotifyCharacteristic(gatt: BluetoothGatt): BluetoothGattCharacteristic? {
        gatt.getService(TripperProtocolEncoder.NORDIC_UART_SERVICE_UUID)
            ?.getCharacteristic(TripperProtocolEncoder.NORDIC_UART_TX_NOTIFY_UUID)
            ?.let { return it }
        val reChar = gatt.getService(TripperProtocolEncoder.RE_TRIPPER_SERVICE_UUID)
            ?.getCharacteristic(TripperProtocolEncoder.RE_TRIPPER_TX_CHAR_UUID)
        if (reChar != null && (reChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
            return reChar
        }
        return null
    }

    private fun resolveTxCharacteristic(gatt: BluetoothGatt): BluetoothGattCharacteristic? {
        val customSvc = customServiceUuid
        val customChar = customTxCharUuid
        if (customSvc != null && customChar != null) {
            gatt.getService(customSvc)?.getCharacteristic(customChar)?.let { return it }
        }
        gatt.getService(TripperProtocolEncoder.RE_TRIPPER_SERVICE_UUID)
            ?.getCharacteristic(TripperProtocolEncoder.RE_TRIPPER_TX_CHAR_UUID)
            ?.let { return it }
        gatt.getService(TripperProtocolEncoder.NORDIC_UART_SERVICE_UUID)
            ?.getCharacteristic(TripperProtocolEncoder.NORDIC_UART_RX_CHAR_UUID)
            ?.let { return it }

        for (service in gatt.services.orEmpty()) {
            for (characteristic in service.characteristics.orEmpty()) {
                val props = characteristic.properties
                val writable = (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                    (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                if (writable) return characteristic
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun startRssiPolling(gatt: BluetoothGatt) {
        rssiPollJob?.cancel()
        rssiPollJob = scope.launch {
            while (_state.value.isConnected) {
                try {
                    if (hasBleScanPermissions()) gatt.readRemoteRssi()
                } catch (_: Exception) {
                }
                delay(5_000L)
            }
        }
    }

    fun release() {
        autoReconnectJob?.cancel()
        try {
            appContext.unregisterReceiver(btStateReceiver)
        } catch (_: Exception) {
        }
        stopScanInternal(updateState = false)
        disconnectInternal(updateState = false, keepAutoReconnect = false)
    }
}
