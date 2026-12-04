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
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.domain.model.BleConnectionState
import com.example.domain.model.BleConnectionStatus
import com.example.domain.model.BleDiagnosticEvent
import com.example.domain.model.BlePacketLog
import com.example.domain.model.ClockTheme
import com.example.domain.model.DiscoveredGattCharacteristic
import com.example.domain.model.EtaDisplayMode
import com.example.domain.model.NightDisplayMode
import com.example.domain.model.PodDisplayState
import com.example.domain.model.ScannedPodDevice
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Production Android BLE GATT Scanner, Bonding Manager & Ignition-On Reconnector
 * for Royal Enfield Tripper Pod (RE_DISP) and compatible BLE UART displays.
 *
 * Implements strict Android BLE GATT serialization:
 *   1. Radio settle delay after stopping scan / closing previous GATT (prevents GATT 133)
 *   2. Main-looper GATT invocations + connection timeout + automatic retry with cache refresh
 *   3. Full BluetoothDevice.ACTION_BOND_STATE_CHANGED tracking for 6-digit Tripper PIN pairing
 *   4. Sequential MTU -> discoverServices -> CCCD descriptor writes -> characteristic reads
 *   5. Already-bonded & OS-connected device surfacing (for Pods that stopped advertising)
 */
class TripperBleManager(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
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
    private var connectJob: Job? = null
    private var connectTimeoutJob: Job? = null
    private var mtuFallbackJob: Job? = null
    private var rssiPollJob: Job? = null
    private var batteryPollJob: Job? = null
    private var autoReconnectJob: Job? = null

    private var pendingDescriptorOp: CompletableDeferred<Int>? = null
    private var pendingReadOp: CompletableDeferred<Int>? = null
    private val serviceDiscoveryTriggered = AtomicBoolean(false)

    private var customServiceUuid: UUID? = null
    private var customTxCharUuid: UUID? = null
    private var showAllDevices: Boolean = false

    private var autoReconnectEnabled: Boolean = true
    private var savedAddress: String = ""
    private var savedName: String = ""
    private var userManuallyDisconnected: Boolean = false

    private var activeTargetAddress: String? = null
    private var activeTargetName: String = "Tripper Pod"
    private var activeAutoConnectMode: Boolean = false
    private var currentAttemptCount: Int = 0
    private var waitingForBondBeforeConnect: Boolean = false
    private var waitingForBondBeforeDiscovery: Boolean = false

    private val discoveredMap = LinkedHashMap<String, ScannedPodDevice>()
    private val packetIdGen = AtomicLong(1L)

    companion object {
        private const val SCAN_WINDOW_MS = 20_000L
        private const val CONNECT_TIMEOUT_MS = 15_000L
        private const val MTU_FALLBACK_TIMEOUT_MS = 2_500L
        private const val GATT_OP_TIMEOUT_MS = 2_500L
        private const val RADIO_SETTLE_DELAY_MS = 350L
        private const val MAX_CONNECT_ATTEMPTS = 3
        private const val REQUESTED_MTU = 185
        private const val MAX_LOG_ENTRIES = 30
        private const val MAX_DIAGNOSTIC_LOGS = 25

        private val RETRYABLE_GATT_ERRORS = setOf(
            8,    // GATT_CONN_TIMEOUT
            19,   // GATT_CONN_TERMINATE_PEER_USER
            22,   // GATT_CONN_TERMINATE_LOCAL_HOST
            34,   // GATT_CONN_LMP_TIMEOUT
            62,   // GATT_CONN_FAIL_ESTABLISH
            133,  // GATT_ERROR (Android Bluedroid/Fluoride generic busy/cache error)
            257   // GATT_FAILURE
        )

        private val TRIPPER_NAME_HINTS = listOf(
            "re_disp", "tripper", "royal", "enfield", "re_", "re-", "re ",
            "meteor", "himalayan", "classic", "hunter", "interceptor",
            "super meteor", "scram", "shotgun", "guerrilla", "bullet",
            "continental", "gt650", "disp", "pod", "nav", "uart", "bt_tripper"
        )

        fun isLikelyTripperName(name: String): Boolean {
            val lower = name.trim().lowercase()
            if (lower.isEmpty()) return false
            return TRIPPER_NAME_HINTS.any { lower.contains(it) }
        }

        fun formatBondState(bondState: Int): String = when (bondState) {
            BluetoothDevice.BOND_BONDED -> "Paired (Bonded)"
            BluetoothDevice.BOND_BONDING -> "Pairing (PIN)…"
            else -> "Not Paired"
        }
    }

    private val btStateReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (state == BluetoothAdapter.STATE_ON) {
                        appendDiagnostic("Bluetooth adapter turned ON")
                        refreshAdapterStatus()
                        refreshBondedDevices()
                        if (autoReconnectEnabled && savedAddress.isNotBlank() && !userManuallyDisconnected) {
                            armAutoReconnectForIgnition()
                        }
                    } else if (state == BluetoothAdapter.STATE_OFF) {
                        appendDiagnostic("Bluetooth adapter turned OFF", isError = true)
                        disconnectInternal(updateState = true, keepAutoReconnect = true)
                        refreshAdapterStatus()
                    }
                }

                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    val prevBondState = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.BOND_NONE)

                    refreshBondedDevices()
                    val addr = device?.address ?: return
                    if (!addr.equals(activeTargetAddress, ignoreCase = true)) return

                    _state.update { it.copy(bondStateLabel = formatBondState(bondState)) }

                    when (bondState) {
                        BluetoothDevice.BOND_BONDING -> {
                            appendDiagnostic("Pairing in progress — enter 6-digit PIN shown on Tripper Pod if prompted")
                            _state.update {
                                it.copy(
                                    status = BleConnectionStatus.BONDING,
                                    statusMessage = "Pairing with $activeTargetName — enter 6-digit PIN shown on Pod…"
                                )
                            }
                        }

                        BluetoothDevice.BOND_BONDED -> {
                            appendDiagnostic("Bluetooth bond established with $activeTargetName")
                            if (waitingForBondBeforeConnect) {
                                waitingForBondBeforeConnect = false
                                connectToDevice(activeTargetAddress!!, activeTargetName, autoConnectOnIgnition = false)
                            } else if (waitingForBondBeforeDiscovery) {
                                waitingForBondBeforeDiscovery = false
                                activeGatt?.let { beginMtuThenDiscovery(it) }
                            }
                        }

                        BluetoothDevice.BOND_NONE -> {
                            if (prevBondState == BluetoothDevice.BOND_BONDING) {
                                waitingForBondBeforeConnect = false
                                waitingForBondBeforeDiscovery = false
                                appendDiagnostic("Pairing canceled or rejected by Tripper Pod", isError = true)
                                _state.update {
                                    it.copy(
                                        status = BleConnectionStatus.ERROR,
                                        statusMessage = "Pairing failed or canceled. Check the 6-digit PIN on the Pod and retry."
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    init {
        try {
            val filter = IntentFilter().apply {
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            }
            ContextCompat.registerReceiver(
                appContext,
                btStateReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Exception) {
        }
        refreshAdapterStatus()
        refreshBondedDevices()
    }

    fun configureAutoReconnect(enabled: Boolean, podAddress: String, podName: String) {
        autoReconnectEnabled = enabled
        savedAddress = podAddress
        savedName = podName
        _state.update { it.copy(isAutoReconnectArmed = enabled && podAddress.isNotBlank()) }

        if (enabled && podAddress.isNotBlank() && !userManuallyDisconnected &&
            !_state.value.isConnected &&
            !_state.value.isConnectingOrSyncing &&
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
        // If already connected, immediately rebind TX characteristic if matching
        val gatt = activeGatt
        if (gatt != null && _state.value.isConnected) {
            val resolved = resolveTxCharacteristic(gatt)
            if (resolved != null) {
                txCharacteristic = resolved
                _state.update {
                    it.copy(
                        activeServiceUuid = resolved.service.uuid.toString(),
                        activeCharacteristicUuid = resolved.uuid.toString()
                    )
                }
            }
        }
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
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
    }

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        val adapter = bluetoothAdapter
        if (adapter == null || !hasBleScanPermissions() || !adapter.isEnabled) {
            _state.update { it.copy(bondedDevices = emptyList()) }
            return
        }

        val osConnectedAddresses: Set<String> = try {
            bluetoothManager?.getConnectedDevices(BluetoothProfile.GATT)
                ?.mapNotNull { it.address?.uppercase() }
                ?.toSet()
                .orEmpty()
        } catch (_: Exception) {
            emptySet()
        }

        val bonded = try {
            adapter.bondedDevices.orEmpty().mapNotNull { dev ->
                val addr = dev.address ?: return@mapNotNull null
                val name = try { dev.name } catch (_: SecurityException) { null }
                    ?.takeIf { it.isNotBlank() } ?: "Paired Bluetooth Device"
                val likely = isLikelyTripperName(name) || addr.equals(savedAddress, ignoreCase = true)
                ScannedPodDevice(
                    name = name,
                    address = addr,
                    rssi = 0,
                    isLikelyTripper = likely,
                    isBonded = true,
                    isSystemConnected = addr.uppercase() in osConnectedAddresses
                )
            }.sortedWith(
                compareByDescending<ScannedPodDevice> { it.isLikelyTripper }
                    .thenByDescending { it.isSystemConnected }
                    .thenBy { it.name.lowercase() }
            )
        } catch (_: Exception) {
            emptyList()
        }

        _state.update { it.copy(bondedDevices = bonded) }
    }

    fun refreshAdapterStatus() {
        val adapter = bluetoothAdapter
        val current = _state.value
        if (current.isConnected || current.isConnectingOrSyncing) return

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
                refreshBondedDevices()
                if (current.status != BleConnectionStatus.SCANNING &&
                    current.status != BleConnectionStatus.WAITING_FOR_BIKE &&
                    current.status != BleConnectionStatus.ERROR
                ) {
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.DISCONNECTED,
                            statusMessage = "Ready to scan or connect to paired Royal Enfield Tripper Pod"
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
                    statusMessage = "BLE scanner unavailable on this Bluetooth adapter"
                )
            }
            return
        }

        autoReconnectJob?.cancel()
        connectJob?.cancel()
        stopScanInternal(updateState = false)
        discoveredMap.clear()
        refreshBondedDevices()

        val settingsBuilder = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            settingsBuilder
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
        }

        try {
            scanner.startScan(null, settingsBuilder.build(), leScanCallback)
            appendDiagnostic("Started aggressive BLE scan (20s window)")
            _state.update {
                it.copy(
                    status = BleConnectionStatus.SCANNING,
                    statusMessage = "Scanning for RE_DISP / Tripper Pod… (turn bike ignition ON)",
                    discoveredDevices = emptyList(),
                    lastGattErrorCode = null
                )
            }
            scanTimeoutJob = scope.launch {
                delay(SCAN_WINDOW_MS)
                stopScan()
            }
        } catch (_: SecurityException) {
            _state.update {
                it.copy(
                    status = BleConnectionStatus.PERMISSION_REQUIRED,
                    statusMessage = "Bluetooth scan permission denied"
                )
            }
        } catch (e: Exception) {
            appendDiagnostic("BLE scan exception: ${e.localizedMessage}", isError = true)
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
            val pairedCount = _state.value.bondedDevices.count { it.isLikelyTripper }
            _state.update {
                it.copy(
                    status = BleConnectionStatus.DISCONNECTED,
                    statusMessage = when {
                        found > 0 -> "Scan complete — $found BLE device(s) found"
                        pairedCount > 0 -> "No new pods advertising — tap your Paired Pod above or close the official RE app"
                        else -> "No Tripper Pod found. Turn bike ignition ON, close official Royal Enfield app, and retry."
                    }
                )
            }
        }
    }

    /**
     * Initiates Bluetooth OS pairing (6-digit PIN prompt on Tripper Pod) if unbonded,
     * then automatically connects to GATT once bonded.
     */
    @SuppressLint("MissingPermission")
    fun pairAndConnect(address: String, fallbackName: String = "Tripper Pod") {
        val adapter = bluetoothAdapter
        if (adapter == null || !hasBleScanPermissions() || !adapter.isEnabled) {
            refreshAdapterStatus()
            return
        }

        val device = try {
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

        if (device.bondState == BluetoothDevice.BOND_BONDED) {
            appendDiagnostic("$fallbackName already paired — connecting directly")
            connectToDevice(address, fallbackName, autoConnectOnIgnition = false)
            return
        }

        userManuallyDisconnected = false
        autoReconnectJob?.cancel()
        connectJob?.cancel()
        stopScanInternal(updateState = false)
        disconnectInternal(updateState = false, keepAutoReconnect = false)

        activeTargetAddress = address
        activeTargetName = fallbackName
        waitingForBondBeforeConnect = true

        _state.update {
            it.copy(
                status = BleConnectionStatus.BONDING,
                connectedDeviceName = fallbackName,
                connectedDeviceAddress = address,
                bondStateLabel = "Pairing (PIN)…",
                statusMessage = "Requesting pairing with $fallbackName — enter 6-digit PIN from Pod…"
            )
        }

        mainHandler.post {
            val started = try {
                device.createBond()
            } catch (e: Exception) {
                appendDiagnostic("createBond failed: ${e.localizedMessage}", isError = true)
                false
            }
            if (!started) {
                waitingForBondBeforeConnect = false
                appendDiagnostic("OS pairing trigger declined — attempting direct BLE GATT connect")
                connectToDevice(address, fallbackName, autoConnectOnIgnition = false)
            } else {
                appendDiagnostic("Initiated OS Bluetooth bond (PIN pairing) for $address")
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
        connectJob?.cancel()
        waitingForBondBeforeConnect = false
        waitingForBondBeforeDiscovery = false

        activeTargetAddress = address
        activeTargetName = fallbackName
        activeAutoConnectMode = autoConnectOnIgnition
        currentAttemptCount = 0

        attemptGattConnect(
            address = address,
            fallbackName = fallbackName,
            autoConnectOnIgnition = autoConnectOnIgnition,
            attemptNumber = 1,
            clearCacheBeforeConnect = false
        )
    }

    @SuppressLint("MissingPermission")
    private fun attemptGattConnect(
        address: String,
        fallbackName: String,
        autoConnectOnIgnition: Boolean,
        attemptNumber: Int,
        clearCacheBeforeConnect: Boolean
    ) {
        val adapter = bluetoothAdapter ?: return
        currentAttemptCount = attemptNumber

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
        activeTargetName = resolvedName
        val bondLabel = try { formatBondState(device.bondState) } catch (_: Exception) { "Unknown" }

        connectJob?.cancel()
        connectJob = scope.launch {
            stopScanInternal(updateState = false)
            disconnectInternal(updateState = false, keepAutoReconnect = false)

            // Critical radio settle delay prevents Android GATT 133 after stopScan()/gatt.close()
            delay(RADIO_SETTLE_DELAY_MS)

            serviceDiscoveryTriggered.set(false)
            _state.update {
                it.copy(
                    status = if (autoConnectOnIgnition) BleConnectionStatus.WAITING_FOR_BIKE else BleConnectionStatus.CONNECTING,
                    connectedDeviceName = resolvedName,
                    connectedDeviceAddress = address,
                    connectionAttempt = attemptNumber,
                    bondStateLabel = bondLabel,
                    lastGattErrorCode = null,
                    statusMessage = if (autoConnectOnIgnition) {
                        "Listening for $resolvedName — auto-connects when bike ignition turns ON"
                    } else if (attemptNumber == 1) {
                        "Connecting to $resolvedName…"
                    } else {
                        "Retrying connection to $resolvedName (attempt $attemptNumber/$MAX_CONNECT_ATTEMPTS)…"
                    }
                )
            }

            // Use TRANSPORT_LE by default; on final retry of dual-mode modules, try TRANSPORT_AUTO
            val transport = if (attemptNumber >= MAX_CONNECT_ATTEMPTS && device.type == BluetoothDevice.DEVICE_TYPE_DUAL) {
                BluetoothDevice.TRANSPORT_AUTO
            } else {
                BluetoothDevice.TRANSPORT_LE
            }
            val transportLabel = if (transport == BluetoothDevice.TRANSPORT_LE) "LE" else "AUTO"
            appendDiagnostic("Attempt $attemptNumber/$MAX_CONNECT_ATTEMPTS → $resolvedName ($address, $transportLabel, $bondLabel)")

            mainHandler.post {
                try {
                    val gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        device.connectGatt(
                            appContext,
                            autoConnectOnIgnition,
                            gattCallback,
                            transport,
                            BluetoothDevice.PHY_LE_1M_MASK,
                            mainHandler
                        )
                    } else {
                        device.connectGatt(
                            appContext,
                            autoConnectOnIgnition,
                            gattCallback,
                            transport
                        )
                    }
                    activeGatt = gatt
                    if (clearCacheBeforeConnect && gatt != null) {
                        if (refreshDeviceCache(gatt)) {
                            appendDiagnostic("Cleared stale Android GATT service cache")
                        }
                    }
                } catch (_: SecurityException) {
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.PERMISSION_REQUIRED,
                            statusMessage = "Bluetooth Connect permission required"
                        )
                    }
                } catch (e: Exception) {
                    appendDiagnostic("connectGatt threw ${e.localizedMessage}", isError = true)
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.ERROR,
                            statusMessage = "Connection failed: ${e.localizedMessage ?: "GATT error"}"
                        )
                    }
                }
            }

            // Enforce 15s connection timeout for manual connects so UI never hangs indefinitely
            if (!autoConnectOnIgnition) {
                connectTimeoutJob?.cancel()
                connectTimeoutJob = scope.launch {
                    delay(CONNECT_TIMEOUT_MS)
                    val cur = _state.value.status
                    if (cur == BleConnectionStatus.CONNECTING || cur == BleConnectionStatus.DISCOVERING_SERVICES) {
                        appendDiagnostic("Connection timed out after ${CONNECT_TIMEOUT_MS / 1000}s (attempt $attemptNumber)", isError = true)
                        handleRetryOrFail(
                            statusCode = 8,
                            reason = "Connection timed out — ensure bike ignition is ON and close official Royal Enfield app"
                        )
                    }
                }
            }
        }
    }

    fun selectDiscoveredCharacteristic(serviceUuidStr: String, charUuidStr: String): Boolean {
        val gatt = activeGatt ?: return false
        val sUuid = TripperProtocolEncoder.parseUuidOrNull(serviceUuidStr) ?: return false
        val cUuid = TripperProtocolEncoder.parseUuidOrNull(charUuidStr) ?: return false
        val found = gatt.getService(sUuid)?.getCharacteristic(cUuid) ?: return false
        txCharacteristic = found
        customServiceUuid = sUuid
        customTxCharUuid = cUuid
        appendDiagnostic("Bound TX characteristic → $charUuidStr")
        _state.update {
            it.copy(
                activeServiceUuid = serviceUuidStr,
                activeCharacteristicUuid = charUuidStr,
                statusMessage = "TX channel locked to ${charUuidStr.take(8)}…"
            )
        }
        return true
    }

    fun armAutoReconnectForIgnition() {
        val addr = savedAddress
        if (!autoReconnectEnabled || addr.isBlank() || userManuallyDisconnected) return
        if (!hasBleScanPermissions() || !isBluetoothEnabled()) return
        if (_state.value.isConnected || _state.value.isWaitingForBike || _state.value.isConnectingOrSyncing) return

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
        connectJob?.cancel()
        connectTimeoutJob?.cancel()
        mtuFallbackJob?.cancel()
        disconnectInternal(updateState = true, keepAutoReconnect = false)
    }

    @SuppressLint("MissingPermission")
    private fun disconnectInternal(updateState: Boolean, keepAutoReconnect: Boolean) {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        mtuFallbackJob?.cancel()
        mtuFallbackJob = null
        rssiPollJob?.cancel()
        rssiPollJob = null
        batteryPollJob?.cancel()
        batteryPollJob = null
        pendingDescriptorOp?.cancel()
        pendingDescriptorOp = null
        pendingReadOp?.cancel()
        pendingReadOp = null
        txCharacteristic = null
        batteryCharacteristic = null
        telemetryNotifyCharacteristic = null

        val gatt = activeGatt
        activeGatt = null
        if (gatt != null && hasBleScanPermissions()) {
            mainHandler.post {
                try {
                    gatt.disconnect()
                    gatt.close()
                } catch (_: Exception) {
                }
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
                    discoveredCharacteristics = emptyList(),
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

            val isBonded = try { device.bondState == BluetoothDevice.BOND_BONDED } catch (_: Exception) { false }
            val isLikelyTripper = isLikelyTripperDevice(name, serviceUuids) ||
                address.equals(savedAddress, ignoreCase = true)

            if (!showAllDevices && name.isBlank() && !isLikelyTripper && !isBonded) return

            val entry = ScannedPodDevice(
                name = name.ifBlank { "Unnamed BLE Device" },
                address = address,
                rssi = result.rssi,
                isLikelyTripper = isLikelyTripper,
                advertisedServiceUuids = serviceUuids,
                isBonded = isBonded,
                lastSeenMs = System.currentTimeMillis()
            )
            discoveredMap[address] = entry
            publishDiscoveredDevices()
        }

        override fun onScanFailed(errorCode: Int) {
            appendDiagnostic("BLE scan failed with Android error code $errorCode", isError = true)
            _state.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "BLE scan failed (code $errorCode). Toggle Bluetooth and retry."
                )
            }
        }
    }

    private fun isLikelyTripperDevice(name: String, advertisedUuids: List<String>): Boolean {
        if (isLikelyTripperName(name)) return true
        val targetUuids = buildSet {
            add(TripperProtocolEncoder.RE_TRIPPER_SERVICE_UUID.toString().lowercase())
            add(TripperProtocolEncoder.ALT_SERIAL_SERVICE_UUID.toString().lowercase())
            add(TripperProtocolEncoder.ISSC_UART_SERVICE_UUID.toString().lowercase())
            add(TripperProtocolEncoder.NORDIC_UART_SERVICE_UUID.toString().lowercase())
            customServiceUuid?.let { add(it.toString().lowercase()) }
        }
        return advertisedUuids.any { it in targetUuids }
    }

    private fun publishDiscoveredDevices() {
        val sorted = discoveredMap.values
            .filter { showAllDevices || it.isLikelyTripper || it.isBonded || it.name != "Unnamed BLE Device" }
            .sortedWith(
                compareByDescending<ScannedPodDevice> { it.isLikelyTripper }
                    .thenByDescending { it.isBonded }
                    .thenByDescending { it.rssi }
            )
        _state.update { it.copy(discoveredDevices = sorted) }
    }

    @SuppressLint("MissingPermission")
    private fun beginMtuThenDiscovery(gatt: BluetoothGatt) {
        serviceDiscoveryTriggered.set(false)
        mtuFallbackJob?.cancel()

        scope.launch {
            // Brief settle delay prevents collision with link-layer parameter updates
            delay(300L)
            if (activeGatt !== gatt) return@launch

            mainHandler.post {
                try {
                    gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                } catch (_: Exception) {
                }
                val mtuStarted = try {
                    gatt.requestMtu(REQUESTED_MTU)
                } catch (_: Exception) {
                    false
                }
                if (mtuStarted) {
                    appendDiagnostic("Requested MTU $REQUESTED_MTU (awaiting callback before service discovery)")
                } else {
                    appendDiagnostic("MTU request skipped — starting GATT service discovery")
                    triggerServiceDiscoveryOnce(gatt)
                }
            }

            // Safety fallback if the Tripper Pod firmware never answers MTU exchange
            mtuFallbackJob = scope.launch {
                delay(MTU_FALLBACK_TIMEOUT_MS)
                if (activeGatt === gatt && !serviceDiscoveryTriggered.get()) {
                    appendDiagnostic("MTU callback timeout — proceeding with service discovery")
                    triggerServiceDiscoveryOnce(gatt)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerServiceDiscoveryOnce(gatt: BluetoothGatt) {
        if (!serviceDiscoveryTriggered.compareAndSet(false, true)) return
        mtuFallbackJob?.cancel()
        scope.launch {
            delay(150L)
            if (activeGatt !== gatt) return@launch
            mainHandler.post {
                val ok = try {
                    gatt.discoverServices()
                } catch (e: Exception) {
                    appendDiagnostic("discoverServices threw ${e.localizedMessage}", isError = true)
                    false
                }
                if (ok) {
                    appendDiagnostic("Discovering Tripper Pod GATT services…")
                } else {
                    appendDiagnostic("discoverServices() returned false", isError = true)
                    handleRetryOrFail(133, "GATT service discovery could not start (GATT 133)")
                }
            }
        }
    }

    private fun handleRetryOrFail(statusCode: Int, reason: String) {
        val targetAddr = activeTargetAddress
        val canRetry = !userManuallyDisconnected &&
            !activeAutoConnectMode &&
            targetAddr != null &&
            currentAttemptCount < MAX_CONNECT_ATTEMPTS &&
            statusCode in RETRYABLE_GATT_ERRORS

        if (canRetry && targetAddr != null) {
            val nextAttempt = currentAttemptCount + 1
            val backoffMs = 600L * nextAttempt
            appendDiagnostic("Transient GATT $statusCode — auto-retrying ($nextAttempt/$MAX_CONNECT_ATTEMPTS) in ${backoffMs}ms")
            _state.update {
                it.copy(
                    status = BleConnectionStatus.CONNECTING,
                    connectionAttempt = nextAttempt,
                    lastGattErrorCode = statusCode,
                    statusMessage = "GATT $statusCode — refreshing cache & retrying ($nextAttempt/$MAX_CONNECT_ATTEMPTS)…"
                )
            }
            connectJob?.cancel()
            connectJob = scope.launch {
                disconnectInternal(updateState = false, keepAutoReconnect = false)
                delay(backoffMs)
                attemptGattConnect(
                    address = targetAddr,
                    fallbackName = activeTargetName,
                    autoConnectOnIgnition = false,
                    attemptNumber = nextAttempt,
                    clearCacheBeforeConnect = true
                )
            }
            return
        }

        // Terminal failure for this attempt sequence — surface actionable error code & advice
        disconnectInternal(updateState = false, keepAutoReconnect = false)
        _state.update {
            it.copy(
                status = BleConnectionStatus.ERROR,
                lastGattErrorCode = statusCode,
                statusMessage = reason
            )
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (activeGatt !== gatt) {
                mainHandler.post { runCatching { gatt.close() } }
                return
            }

            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                val bondState = try { gatt.device.bondState } catch (_: Exception) { BluetoothDevice.BOND_NONE }
                appendDiagnostic("GATT link connected (status=0, bond=${formatBondState(bondState)})")

                if (bondState == BluetoothDevice.BOND_BONDING) {
                    waitingForBondBeforeDiscovery = true
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.BONDING,
                            bondStateLabel = formatBondState(bondState),
                            statusMessage = "Connected — waiting for 6-digit Pod PIN pairing to finish…"
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.DISCOVERING_SERVICES,
                            bondStateLabel = formatBondState(bondState),
                            statusMessage = "Link established — syncing Tripper GATT services…"
                        )
                    }
                    beginMtuThenDiscovery(gatt)
                }
                return
            }

            // Disconnected or error status
            val wasConnected = _state.value.isConnected
            val detail = TripperProtocolEncoder.describeGattStatus(status)
            appendDiagnostic("GATT state=$newState status=$status ($detail)", isError = status != BluetoothGatt.GATT_SUCCESS)

            if (status != BluetoothGatt.GATT_SUCCESS && !wasConnected && !activeAutoConnectMode) {
                handleRetryOrFail(status, detail)
                return
            }

            val shouldAutoReconnect = autoReconnectEnabled && savedAddress.isNotBlank() && !userManuallyDisconnected
            disconnectInternal(updateState = true, keepAutoReconnect = shouldAutoReconnect)
            if (shouldAutoReconnect) {
                armAutoReconnectForIgnition()
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (activeGatt !== gatt) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                appendDiagnostic("Negotiated BLE MTU = $mtu bytes")
                _state.update { it.copy(negotiatedMtu = mtu) }
            } else {
                appendDiagnostic("MTU negotiation returned status $status (using default MTU 23)")
            }
            // Now that MTU callback has completed, safely run discoverServices()
            triggerServiceDiscoveryOnce(gatt)
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (activeGatt !== gatt) return
            connectTimeoutJob?.cancel()

            if (status == BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION ||
                status == BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION
            ) {
                appendDiagnostic("Pod requires encrypted bond (status $status) — triggering PIN pairing")
                waitingForBondBeforeDiscovery = true
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.BONDING,
                        statusMessage = "Tripper Pod requires PIN pairing — accept prompt & enter 6-digit PIN…"
                    )
                }
                mainHandler.post { runCatching { gatt.device.createBond() } }
                return
            }

            if (status != BluetoothGatt.GATT_SUCCESS) {
                val detail = TripperProtocolEncoder.describeGattStatus(status)
                appendDiagnostic("Service discovery failed: $detail", isError = true)
                handleRetryOrFail(status, "GATT discovery failed: $detail")
                return
            }

            val allChars = collectDiscoveredCharacteristics(gatt)
            val serviceCount = gatt.services.orEmpty().size
            appendDiagnostic("Discovered $serviceCount services / ${allChars.size} characteristics (${allChars.count { it.isWritable }} writable)")

            if (serviceCount == 0) {
                appendDiagnostic("Zero services returned — refreshing cache & retrying", isError = true)
                handleRetryOrFail(133, "Connected, but Pod returned 0 GATT services (stale cache or busy)")
                return
            }

            val resolvedChar = resolveTxCharacteristic(gatt)
            if (resolvedChar == null) {
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.ERROR,
                        discoveredCharacteristics = allChars,
                        statusMessage = "Connected ($serviceCount services), but no writable GATT characteristic found. Check GATT Inspector below."
                    )
                }
                return
            }

            txCharacteristic = resolvedChar
            batteryCharacteristic = gatt.getService(TripperProtocolEncoder.BATTERY_SERVICE_UUID)
                ?.getCharacteristic(TripperProtocolEncoder.BATTERY_LEVEL_CHAR_UUID)
            telemetryNotifyCharacteristic = resolveTelemetryNotifyCharacteristic(gatt)

            val bondLabel = try { formatBondState(gatt.device.bondState) } catch (_: Exception) { "Unknown" }
            appendDiagnostic("Synced! Active TX=${resolvedChar.uuid} on service ${resolvedChar.service.uuid}")

            _state.update {
                it.copy(
                    status = BleConnectionStatus.CONNECTED,
                    activeServiceUuid = resolvedChar.service.uuid.toString(),
                    activeCharacteristicUuid = resolvedChar.uuid.toString(),
                    discoveredCharacteristics = allChars,
                    bondStateLabel = bondLabel,
                    lastGattErrorCode = null,
                    isBatteryServiceSupported = batteryCharacteristic != null || telemetryNotifyCharacteristic != null,
                    statusMessage = "Synced with ${it.connectedDeviceName ?: "Tripper Pod"}"
                )
            }
            refreshBondedDevices()
            initializeBatteryMonitoring(gatt)
            startRssiPolling(gatt)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            pendingDescriptorOp?.complete(status)
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION ||
                status == BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION
            ) {
                appendDiagnostic("Write rejected (status $status) — Pod needs PIN pairing!", isError = true)
                mainHandler.post { runCatching { gatt.device.createBond() } }
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            pendingReadOp?.complete(status)
            if (status == BluetoothGatt.GATT_SUCCESS) {
                handleIncomingCharacteristicBytes(characteristic.uuid, value)
            }
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            pendingReadOp?.complete(status)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && status == BluetoothGatt.GATT_SUCCESS) {
                characteristic.value?.let { handleIncomingCharacteristicBytes(characteristic.uuid, it) }
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleIncomingCharacteristicBytes(characteristic.uuid, value)
        }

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

    private fun collectDiscoveredCharacteristics(gatt: BluetoothGatt): List<DiscoveredGattCharacteristic> {
        val result = mutableListOf<DiscoveredGattCharacteristic>()
        for (service in gatt.services.orEmpty()) {
            val isStd = TripperProtocolEncoder.isStandardBluetoothSigInfrastructureService(service.uuid)
            for (ch in service.characteristics.orEmpty()) {
                val p = ch.properties
                result.add(
                    DiscoveredGattCharacteristic(
                        serviceUuid = service.uuid.toString(),
                        characteristicUuid = ch.uuid.toString(),
                        canWrite = (p and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0,
                        canWriteNoResponse = (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0,
                        canNotify = (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                            (p and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0,
                        canRead = (p and BluetoothGattCharacteristic.PROPERTY_READ) != 0,
                        isStandardSigService = isStd
                    )
                )
            }
        }
        return result.sortedWith(
            compareBy<DiscoveredGattCharacteristic> { it.isStandardSigService }
                .thenByDescending { it.isWritable }
        )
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
            delay(400L)
            val batChar = batteryCharacteristic
            if (batChar != null && hasBleScanPermissions() && activeGatt === gatt) {
                if ((batChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                    enableNotificationsSuspending(gatt, batChar)
                }
                readCharacteristicSuspending(gatt, batChar)
            }

            val telemetryChar = telemetryNotifyCharacteristic
            if (telemetryChar != null && telemetryChar != batChar && hasBleScanPermissions() && activeGatt === gatt) {
                enableNotificationsSuspending(gatt, telemetryChar)
            }

            while (_state.value.isConnected && batChar != null && activeGatt === gatt) {
                delay(60_000L)
                if (_state.value.isConnected && hasBleScanPermissions() && activeGatt === gatt) {
                    readCharacteristicSuspending(gatt, batChar)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun enableNotificationsSuspending(gatt: BluetoothGatt, char: BluetoothGattCharacteristic) {
        val cccd = char.getDescriptor(TripperProtocolEncoder.CCCD_UUID) ?: return
        val deferred = CompletableDeferred<Int>()
        pendingDescriptorOp = deferred
        try {
            gatt.setCharacteristicNotification(char, true)
            val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(cccd)
            }
            if (started) {
                withTimeoutOrNull(GATT_OP_TIMEOUT_MS) { deferred.await() }
            }
        } catch (_: Exception) {
        } finally {
            if (pendingDescriptorOp === deferred) pendingDescriptorOp = null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun readCharacteristicSuspending(gatt: BluetoothGatt, char: BluetoothGattCharacteristic) {
        val deferred = CompletableDeferred<Int>()
        pendingReadOp = deferred
        try {
            if (gatt.readCharacteristic(char)) {
                withTimeoutOrNull(GATT_OP_TIMEOUT_MS) { deferred.await() }
            }
        } catch (_: Exception) {
        } finally {
            if (pendingReadOp === deferred) pendingReadOp = null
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
        // 1. Explicit user-configured Custom GATT UUID
        val customSvc = customServiceUuid
        val customChar = customTxCharUuid
        if (customSvc != null && customChar != null) {
            gatt.getService(customSvc)?.getCharacteristic(customChar)?.let { return it }
        }
        // 2. Known Tripper / UART services
        gatt.getService(TripperProtocolEncoder.RE_TRIPPER_SERVICE_UUID)
            ?.getCharacteristic(TripperProtocolEncoder.RE_TRIPPER_TX_CHAR_UUID)
            ?.let { return it }
        gatt.getService(TripperProtocolEncoder.NORDIC_UART_SERVICE_UUID)
            ?.getCharacteristic(TripperProtocolEncoder.NORDIC_UART_RX_CHAR_UUID)
            ?.let { return it }
        gatt.getService(TripperProtocolEncoder.ISSC_UART_SERVICE_UUID)
            ?.getCharacteristic(TripperProtocolEncoder.ISSC_UART_TX_CHAR_UUID)
            ?.let { return it }
        gatt.getService(TripperProtocolEncoder.ALT_SERIAL_SERVICE_UUID)
            ?.getCharacteristic(TripperProtocolEncoder.ALT_SERIAL_TX_CHAR_UUID)
            ?.let { return it }

        // 3. First writable characteristic in a non-standard vendor/custom service (skip 0x1800/0x1801/0x180A/0x180F!)
        val vendorWritable = gatt.services.orEmpty()
            .filterNot { TripperProtocolEncoder.isStandardBluetoothSigInfrastructureService(it.uuid) }
            .flatMap { it.characteristics.orEmpty() }
            .filter { ch ->
                val p = ch.properties
                (p and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                    (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            }
        vendorWritable.firstOrNull {
            (it.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
        }?.let { return it }
        vendorWritable.firstOrNull()?.let { return it }

        // 4. Last-resort fallback: any writable characteristic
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

    /**
     * Clears Android's hidden internal GATT service cache via safe reflection.
     * Prevents stale service handles when switching from the official Royal Enfield app.
     */
    private fun refreshDeviceCache(gatt: BluetoothGatt): Boolean = try {
        val method = gatt.javaClass.getMethod("refresh")
        (method.invoke(gatt) as? Boolean) == true
    } catch (_: Exception) {
        false
    }

    @SuppressLint("MissingPermission")
    private fun startRssiPolling(gatt: BluetoothGatt) {
        rssiPollJob?.cancel()
        rssiPollJob = scope.launch {
            while (_state.value.isConnected && activeGatt === gatt) {
                try {
                    if (hasBleScanPermissions()) gatt.readRemoteRssi()
                } catch (_: Exception) {
                }
                delay(5_000L)
            }
        }
    }

    private fun appendDiagnostic(message: String, isError: Boolean = false) {
        val event = BleDiagnosticEvent(
            timestampMs = System.currentTimeMillis(),
            message = message,
            isError = isError
        )
        _state.update { prev ->
            prev.copy(diagnosticLogs = (listOf(event) + prev.diagnosticLogs).take(MAX_DIAGNOSTIC_LOGS))
        }
    }

    fun release() {
        autoReconnectJob?.cancel()
        connectJob?.cancel()
        connectTimeoutJob?.cancel()
        mtuFallbackJob?.cancel()
        try {
            appContext.unregisterReceiver(btStateReceiver)
        } catch (_: Exception) {
        }
        stopScanInternal(updateState = false)
        disconnectInternal(updateState = false, keepAutoReconnect = false)
    }
}
