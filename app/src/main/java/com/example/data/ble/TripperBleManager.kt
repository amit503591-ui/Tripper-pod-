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
import android.bluetooth.BluetoothSocket
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.io.OutputStream
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Production Android BLE GATT Scanner, Bonding Manager & Ignition-On Reconnector
 * for Royal Enfield Tripper Pod (RE_DISP) and compatible BLE navigation displays.
 *
 * Key Android BLE reliability guarantees:
 *  1. Preserves live BluetoothDevice handles from ScanResult / bondedDevices / GATT profile
 *     so BLE Random/RPA address types are never lost via getRemoteDevice(mac).
 *  2. Synchronously stops LE scan, cancels Classic discovery, and closes prior GATT on Main
 *     thread before waiting for radio settle delay (prevents GATT 133 / 62 / 8).
 *  3. Uses escalating 3-step connect strategy (Direct LE -> Auto-Sync LE -> Auto Transport)
 *     via the widely compatible 4-arg connectGatt(context, autoConnect, cb, transport).
 *  4. Runs discoverServices() FIRST after STATE_CONNECTED; optional MTU & CCCD setup run
 *     sequentially AFTER connection is ready under a single GATT operation mutex.
 *  5. Registers system Bluetooth BroadcastReceiver with RECEIVER_EXPORTED + polling watchdog
 *     so 6-digit PIN bonding callbacks never get dropped on Android 13–16.
 *  6. Serializes all GATT writes, reads, and descriptor writes through a single mutex queue.
 */
class TripperBleManager(private val appContext: Context) {

    private data class QueuedGattWrite(
        val gatt: BluetoothGatt,
        val characteristic: BluetoothGattCharacteristic,
        val payload: ByteArray
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val _state = MutableStateFlow(BleConnectionState())
    val state: StateFlow<BleConnectionState> = _state.asStateFlow()

    /** Live BluetoothDevice cache preserving BLE public/random address types across scan -> connect. */
    private val cachedDevices = ConcurrentHashMap<String, BluetoothDevice>()

    private val gattLock = Any()
    private val connectSessionGen = AtomicLong(0L)

    @Volatile
    private var activeSessionId: Long = 0L
    @Volatile
    private var activeGatt: BluetoothGatt? = null
    @Volatile
    private var activeRfcommSocket: BluetoothSocket? = null
    @Volatile
    private var activeRfcommOut: OutputStream? = null
    @Volatile
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    @Volatile
    private var batteryCharacteristic: BluetoothGattCharacteristic? = null
    @Volatile
    private var telemetryNotifyCharacteristic: BluetoothGattCharacteristic? = null

    private var scanTimeoutJob: Job? = null
    private var connectJob: Job? = null
    private var connectTimeoutJob: Job? = null
    private var bondWatchdogJob: Job? = null
    private var postConnectSetupJob: Job? = null
    private var rfcommMonitorJob: Job? = null
    private var rssiPollJob: Job? = null
    private var batteryPollJob: Job? = null
    private var reDispKeepaliveJob: Job? = null
    private var autoReconnectJob: Job? = null

    @Volatile
    private var isReDispSession: Boolean = false
    @Volatile
    private var lastReDispNavFrame: ByteArray? = null
    @Volatile
    private var lastReDispTxMs: Long = 0L
    @Volatile
    private var isReDispCallAlertActive: Boolean = false
    @Volatile
    private var use24HourClock: Boolean = true
    @Volatile
    private var forceShowPinOnReDisp: Boolean = false
    /** Tracks MAC addresses confirmed to advertise/use the native RE_DISP GATT service (`01FF0100-…`). */
    private val knownReDispAddresses = ConcurrentHashMap.newKeySet<String>()

    private val gattOpMutex = Mutex()
    private val writeChannel = Channel<QueuedGattWrite>(capacity = 32)
    private var writePumpJob: Job? = null

    @Volatile
    private var pendingMtuOp: CompletableDeferred<Int>? = null
    @Volatile
    private var pendingDescriptorOp: CompletableDeferred<Int>? = null
    @Volatile
    private var pendingReadOp: CompletableDeferred<Int>? = null
    @Volatile
    private var pendingWriteOp: CompletableDeferred<Int>? = null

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
    private val gattServerManager = TripperGattServerManager(
        appContext = appContext,
        bluetoothManager = bluetoothManager,
        hasConnectPermission = { hasBleScanPermissions() },
        onLog = { msg, isErr -> appendDiagnostic(msg, isError = isErr) }
    )

    private var requestBondOnConnected: Boolean = false
    private var waitingForBondBeforeConnect: Boolean = false
    private var waitingForBondBeforeDiscovery: Boolean = false
    private var autoBondTriedThisSession: Boolean = false
    private var classicSppTriedThisSession: Boolean = false
    @Volatile
    private var pairingRequestReceivedThisSession: Boolean = false
    private var authProbeDoneThisSession: Boolean = false
    private val loggedScanAddresses = ConcurrentHashMap.newKeySet<String>()

    private val discoveredMap = LinkedHashMap<String, ScannedPodDevice>()
    private val packetIdGen = AtomicLong(1L)

    companion object {
        private const val SCAN_WINDOW_MS = 20_000L
        private const val POST_CONNECT_DISCOVERY_DELAY_MS = 600L
        private const val SERVICE_DISCOVERY_TIMEOUT_MS = 12_000L
        private const val BOND_WATCHDOG_TIMEOUT_MS = 45_000L
        private const val BOND_DISCONNECT_GRACE_MS = 6_000L
        private const val GATT_OP_TIMEOUT_MS = 2_000L
        private const val REQUESTED_MTU = 185
        private const val MAX_LOG_ENTRIES = 30
        private const val MAX_DIAGNOSTIC_LOGS = 60

        fun isLikelyTripperName(name: String): Boolean = BleConnectionSupport.isLikelyTripperName(name)
        fun formatBondState(bondState: Int): String = BleConnectionSupport.formatBondState(bondState)
    }

    private val btStateReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (btState == BluetoothAdapter.STATE_ON) {
                        appendDiagnostic("Bluetooth adapter turned ON")
                        refreshAdapterStatus()
                        refreshBondedDevices()
                        if (autoReconnectEnabled && savedAddress.isNotBlank() && !userManuallyDisconnected) {
                            armAutoReconnectForIgnition()
                        }
                    } else if (btState == BluetoothAdapter.STATE_OFF) {
                        appendDiagnostic("Bluetooth adapter turned OFF", isError = true)
                        scope.launch { disconnectInternal(updateState = true, keepAutoReconnect = true) }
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

                    device?.address?.let { cachedDevices[it.uppercase()] = device }
                    refreshBondedDevices()
                    val addr = device?.address ?: return
                    if (!addr.equals(activeTargetAddress, ignoreCase = true)) return

                    handleBondStateTransition(device, bondState, prevBondState)
                }

                BluetoothDevice.ACTION_PAIRING_REQUEST -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val variant = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1)
                    val addr = device?.address
                    if (addr != null && addr.equals(activeTargetAddress, ignoreCase = true)) {
                        pairingRequestReceivedThisSession = true
                        val variantLabel = BleConnectionSupport.formatPairingVariant(variant)
                        appendDiagnostic("OS pairing prompt received ($variantLabel) — check Tripper Pod for 6-digit PIN")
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
                addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            }
            // System Bluetooth broadcasts originate from the OS Bluetooth process;
            // RECEIVER_EXPORTED is required on Android 13–16 so ACTION_BOND_STATE_CHANGED is delivered.
            ContextCompat.registerReceiver(
                appContext,
                btStateReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Exception) {
        }
        startWritePump()
        refreshAdapterStatus()
        refreshBondedDevices()
    }

    @SuppressLint("MissingPermission")
    private fun handleBondStateTransition(
        device: BluetoothDevice,
        bondState: Int,
        prevBondState: Int
    ) {
        _state.update { it.copy(bondStateLabel = formatBondState(bondState)) }

        when (bondState) {
            BluetoothDevice.BOND_BONDING -> {
                connectTimeoutJob?.cancel()
                appendDiagnostic("PIN pairing in progress — enter 6-digit PIN shown on Tripper Pod")
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.BONDING,
                        statusMessage = "Pairing with $activeTargetName — enter 6-digit PIN shown on Pod…"
                    )
                }
                startBondWatchdog(device)
            }

            BluetoothDevice.BOND_BONDED -> {
                bondWatchdogJob?.cancel()
                requestBondOnConnected = false
                appendDiagnostic("Bluetooth bond established with $activeTargetName")
                if (waitingForBondBeforeConnect) {
                    waitingForBondBeforeConnect = false
                    val target = activeTargetAddress ?: device.address
                    scope.launch {
                        delay(600L) // Let OS persist Bluetooth LTK link keys before opening GATT
                        connectToDevice(target, activeTargetName, autoConnectOnIgnition = false)
                    }
                } else if (waitingForBondBeforeDiscovery) {
                    waitingForBondBeforeDiscovery = false
                    val gatt = synchronized(gattLock) { activeGatt }
                    val sessionId = activeSessionId
                    if (gatt != null) {
                        serviceDiscoveryTriggered.set(false)
                        _state.update {
                            it.copy(
                                status = BleConnectionStatus.DISCOVERING_SERVICES,
                                statusMessage = "Paired! Discovering Tripper Pod services…"
                            )
                        }
                        scheduleServiceDiscovery(gatt, sessionId, delayMs = 600L)
                    } else {
                        val target = activeTargetAddress ?: device.address
                        scope.launch {
                            delay(600L)
                            connectToDevice(target, activeTargetName, autoConnectOnIgnition = false)
                        }
                    }
                }
            }

            BluetoothDevice.BOND_NONE -> {
                if (prevBondState == BluetoothDevice.BOND_BONDING) {
                    bondWatchdogJob?.cancel()
                    waitingForBondBeforeConnect = false
                    waitingForBondBeforeDiscovery = false
                    appendDiagnostic("PIN pairing canceled or rejected by Tripper Pod", isError = true)
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.ERROR,
                            statusMessage = "Pairing canceled or wrong PIN. Check the 6-digit PIN on your Pod and retry."
                        )
                    }
                }
            }
        }
    }

    /**
     * Fallback polling guard during PIN pairing so even if an OEM Android build
     * delays or drops ACTION_BOND_STATE_CHANGED, BOND_BONDED is detected promptly.
     */
    @SuppressLint("MissingPermission")
    private fun startBondWatchdog(device: BluetoothDevice, fallbackGatt: BluetoothGatt? = null, sessionId: Long = 0L) {
        bondWatchdogJob?.cancel()
        bondWatchdogJob = scope.launch {
            val startedAtMs = System.currentTimeMillis()
            val deadline = startedAtMs + BOND_WATCHDOG_TIMEOUT_MS
            while (System.currentTimeMillis() < deadline &&
                (waitingForBondBeforeConnect || waitingForBondBeforeDiscovery)
            ) {
                delay(1_200L)
                val elapsedMs = System.currentTimeMillis() - startedAtMs
                val currentBond = try {
                    device.bondState
                } catch (_: Exception) {
                    BluetoothDevice.BOND_NONE
                }
                if (currentBond == BluetoothDevice.BOND_BONDED) {
                    handleBondStateTransition(device, BluetoothDevice.BOND_BONDED, BluetoothDevice.BOND_BONDING)
                    return@launch
                }

                // If raw createBond() got zero response from Meteor 350 Tripper Pod v12.10
                // (never entered BOND_BONDING and no ACTION_PAIRING_REQUEST arrived), fall back
                // to GATT service discovery + safe read/CCCD auth probe so the Pod itself can
                // trigger SMP pairing / display its 6-digit PIN instead of hanging 45s.
                if (BleConnectionSupport.shouldFallbackFromSilentBond(
                        bondState = currentBond,
                        elapsedMs = elapsedMs,
                        pairingRequestReceived = pairingRequestReceivedThisSession
                    )
                ) {
                    val active = synchronized(gattLock) { activeGatt }
                    if (fallbackGatt != null && active === fallbackGatt && sessionId == activeSessionId) {
                        waitingForBondBeforeDiscovery = false
                        appendDiagnostic("No OS pairing prompt after ${elapsedMs / 1000}s — running GATT discovery + auth probe to wake Pod PIN")
                        serviceDiscoveryTriggered.set(false)
                        _state.update {
                            it.copy(
                                status = BleConnectionStatus.DISCOVERING_SERVICES,
                                statusMessage = "Checking Tripper Pod services to trigger 6-digit PIN…"
                            )
                        }
                        scheduleServiceDiscovery(fallbackGatt, sessionId, delayMs = 250L)
                        return@launch
                    } else if (active == null) {
                        waitingForBondBeforeConnect = false
                        waitingForBondBeforeDiscovery = false
                        appendDiagnostic("No OS pairing response after ${elapsedMs / 1000}s and LE link is down", isError = true)
                        _state.update {
                            it.copy(
                                status = BleConnectionStatus.ERROR,
                                statusMessage = "Tripper Pod did not respond to pairing. Turn physical key OFF 10s → ON, close official RE app, and tap Pair PIN."
                            )
                        }
                        return@launch
                    }
                } else if (currentBond == BluetoothDevice.BOND_NONE &&
                    _state.value.status == BleConnectionStatus.BONDING &&
                    elapsedMs > BOND_DISCONNECT_GRACE_MS &&
                    synchronized(gattLock) { activeGatt } == null &&
                    !pairingRequestReceivedThisSession
                ) {
                    handleBondStateTransition(device, BluetoothDevice.BOND_NONE, BluetoothDevice.BOND_BONDING)
                    return@launch
                }
            }
            if (waitingForBondBeforeConnect || waitingForBondBeforeDiscovery) {
                waitingForBondBeforeConnect = false
                waitingForBondBeforeDiscovery = false
                appendDiagnostic("PIN pairing timed out after 45s", isError = true)
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.ERROR,
                        statusMessage = "Pairing timed out. Turn physical key OFF 10s → ON and tap Pair PIN within 2 minutes."
                    )
                }
            }
        }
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
            _state.value.status != BleConnectionStatus.ERROR &&
            hasBleScanPermissions() && isBluetoothEnabled()
        ) {
            armAutoReconnectForIgnition()
        } else if (!enabled && _state.value.isWaitingForBike) {
            autoReconnectJob?.cancel()
            scope.launch { disconnectInternal(updateState = true, keepAutoReconnect = false) }
        }
    }

    fun updateCustomUuids(serviceUuidRaw: String, txCharUuidRaw: String) {
        customServiceUuid = TripperProtocolEncoder.parseUuidOrNull(serviceUuidRaw)
        customTxCharUuid = TripperProtocolEncoder.parseUuidOrNull(txCharUuidRaw)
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

    /**
     * Android 11 (API 30) and lower silently return 0 BLE scan results when system
     * Location Services (GPS) are turned off, without emitting an error callback.
     */
    fun isLocationServicesEnabled(): Boolean {
        return try {
            val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm?.isLocationEnabled == true
            } else {
                @Suppress("DEPRECATION")
                Settings.Secure.getInt(
                    appContext.contentResolver,
                    Settings.Secure.LOCATION_MODE,
                    Settings.Secure.LOCATION_MODE_OFF
                ) != Settings.Secure.LOCATION_MODE_OFF
            }
        } catch (_: Exception) {
            true
        }
    }

    @SuppressLint("MissingPermission")
    private fun resolveBluetoothDevice(adapter: BluetoothAdapter, address: String): BluetoothDevice? {
        val normalized = address.trim().uppercase()
        cachedDevices[normalized]?.let { return it }

        // Check bonded devices list before falling back to getRemoteDevice (preserves device type/metadata)
        try {
            adapter.bondedDevices.orEmpty()
                .firstOrNull { it.address.equals(normalized, ignoreCase = true) }
                ?.let {
                    cachedDevices[normalized] = it
                    return it
                }
        } catch (_: Exception) {
        }

        return try {
            adapter.getRemoteDevice(normalized)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        val adapter = bluetoothAdapter
        if (adapter == null || !hasBleScanPermissions() || !adapter.isEnabled) {
            _state.update { it.copy(bondedDevices = emptyList()) }
            return
        }

        val osConnectedDevices: List<BluetoothDevice> = try {
            bluetoothManager?.getConnectedDevices(BluetoothProfile.GATT).orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        osConnectedDevices.forEach { dev ->
            dev.address?.let { cachedDevices[it.uppercase()] = dev }
        }
        val osConnectedAddresses = osConnectedDevices.mapNotNull { it.address?.uppercase() }.toSet()

        val bonded = try {
            adapter.bondedDevices.orEmpty().mapNotNull { dev ->
                val addr = dev.address ?: return@mapNotNull null
                cachedDevices[addr.uppercase()] = dev
                val name = try { dev.name } catch (_: SecurityException) { null }
                    ?.takeIf { it.isNotBlank() } ?: "Paired Bluetooth Device"
                val devType = try { dev.type } catch (_: Exception) { BluetoothDevice.DEVICE_TYPE_UNKNOWN }
                val likely = isLikelyTripperName(name) || addr.equals(savedAddress, ignoreCase = true)
                ScannedPodDevice(
                    name = name,
                    address = addr,
                    rssi = 0,
                    isLikelyTripper = likely,
                    isBonded = true,
                    isSystemConnected = addr.uppercase() in osConnectedAddresses,
                    deviceTypeLabel = BleConnectionSupport.formatDeviceType(devType)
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
                            statusMessage = "Ready to scan or connect to Royal Enfield Tripper Pod"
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
            appendDiagnostic(
                "Cannot scan: adapter=${adapter != null} perm=${hasBleScanPermissions()} bt=${adapter?.isEnabled == true}",
                isError = true
            )
            refreshAdapterStatus()
            return
        }
        val locationOn = isLocationServicesEnabled()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && !locationOn) {
            appendDiagnostic(
                "Location Services (GPS) is OFF — Android ${Build.VERSION.SDK_INT} requires Location ON for BLE scans",
                isError = true
            )
            _state.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    statusMessage = "Turn on Location (GPS) to scan for your Tripper Pod on Android ${Build.VERSION.SDK_INT}."
                )
            }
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
        bondWatchdogJob?.cancel()

        scope.launch {
            // Close any lingering WAITING_FOR_BIKE / stale GATT slot before scanning
            if (!_state.value.isConnected && activeGatt != null) {
                disconnectInternal(updateState = false, keepAutoReconnect = false)
                delay(250L)
            }
            stopScanOnMain(updateState = false)

            discoveredMap.clear()
            loggedScanAddresses.clear()
            refreshBondedDevices()

            val settingsBuilder = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                settingsBuilder
                    .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                    .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                    .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            }

            withContext(Dispatchers.Main.immediate) {
                try {
                    if (adapter.isDiscovering) {
                        runCatching { adapter.cancelDiscovery() }
                    }
                    scanner.startScan(null, settingsBuilder.build(), leScanCallback)
                    appendDiagnostic("Started low-latency BLE scan (20s, API ${Build.VERSION.SDK_INT}, loc=${if (locationOn) "ON" else "OFF"}, bt=ON)")
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.SCANNING,
                            statusMessage = "Scanning for RE_DISP / Tripper Pod… (keep bike ignition ON)",
                            discoveredDevices = emptyList(),
                            lastGattErrorCode = null
                        )
                    }
                    scanTimeoutJob?.cancel()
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
        }
    }

    fun stopScan() {
        scope.launch { stopScanOnMain(updateState = true) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun stopScanOnMain(updateState: Boolean) {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        withContext(Dispatchers.Main.immediate) {
            if (hasBleScanPermissions()) {
                runCatching { bluetoothAdapter?.bluetoothLeScanner?.stopScan(leScanCallback) }
                runCatching {
                    val adapter = bluetoothAdapter
                    if (adapter != null && adapter.isDiscovering) {
                        adapter.cancelDiscovery()
                    }
                }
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
                        pairedCount > 0 -> "No new pods advertising — tap your Paired Pod below or close the official RE app"
                        else -> "No Tripper Pod found. Turn bike ignition ON, close official Royal Enfield app, and retry."
                    }
                )
            }
        }
    }

    /**
     * Initiates reliable BLE LE-first 6-digit PIN pairing for Royal Enfield Tripper Pod (RE_DISP).
     *
     * CRITICAL: Never calls `device.createBond()` blindly while disconnected, because Android
     * may attempt a Classic BR/EDR page on Dual-Mode/Unknown peripherals — causing zero response
     * from the Tripper Pod screen. Instead, we open an active `TRANSPORT_LE` GATT link FIRST
     * and invoke `gatt.device.createBond()` over the live LE link so Android sends a real
     * BLE SMP Pairing Request and the Pod displays its 6-digit PIN.
     */
    @SuppressLint("MissingPermission")
    fun pairAndConnect(address: String, fallbackName: String = "Tripper Pod") {
        val adapter = bluetoothAdapter
        if (adapter == null || !hasBleScanPermissions() || !adapter.isEnabled) {
            appendDiagnostic("Cannot pair: perm=${hasBleScanPermissions()} bt=${adapter?.isEnabled == true}", isError = true)
            refreshAdapterStatus()
            return
        }

        val device = resolveBluetoothDevice(adapter, address)
        if (device == null) {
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
        val isReDispTarget = BleConnectionSupport.shouldUseAppLayerPinPairing(
            name = resolvedName,
            isKnownReDispService = knownReDispAddresses.contains(address.uppercase())
        ) || BleConnectionSupport.isReDispName(fallbackName)

        if (!isReDispTarget && device.bondState == BluetoothDevice.BOND_BONDED) {
            appendDiagnostic("$resolvedName already paired — connecting directly over BLE LE")
            connectToDevice(address, resolvedName, autoConnectOnIgnition = false)
            return
        }

        userManuallyDisconnected = false
        autoReconnectJob?.cancel()
        connectJob?.cancel()
        bondWatchdogJob?.cancel()
        waitingForBondBeforeConnect = false
        waitingForBondBeforeDiscovery = false
        classicSppTriedThisSession = false
        pairingRequestReceivedThisSession = false
        authProbeDoneThisSession = false
        gattServerManager.ensureStarted()

        activeTargetAddress = address
        activeTargetName = resolvedName
        activeAutoConnectMode = false
        currentAttemptCount = 0

        if (isReDispTarget) {
            // Native RE_DISP displays its 6-digit PIN only after GATT connect -> discoverServices
            // -> CCCD enable on 01FF0101 -> PKT_PIN_SHOW (0x21 0x01), NOT raw OS createBond().
            forceShowPinOnReDisp = true
            requestBondOnConnected = false
            autoBondTriedThisSession = false
            appendDiagnostic("Starting RE_DISP GATT PIN pairing (discover → CCCD → 21 01) → $resolvedName ($address)")
        } else {
            forceShowPinOnReDisp = false
            requestBondOnConnected = true
            autoBondTriedThisSession = true
            appendDiagnostic("Starting LE-first PIN pairing → $resolvedName ($address)")
        }
        attemptGattConnect(
            address = address,
            fallbackName = resolvedName,
            autoConnectOnIgnition = false,
            attemptNumber = 1
        )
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
        bondWatchdogJob?.cancel()
        requestBondOnConnected = false
        forceShowPinOnReDisp = false
        waitingForBondBeforeConnect = false
        waitingForBondBeforeDiscovery = false
        autoBondTriedThisSession = false
        classicSppTriedThisSession = false
        pairingRequestReceivedThisSession = false
        authProbeDoneThisSession = false
        gattServerManager.ensureStarted()

        activeTargetAddress = address
        activeTargetName = fallbackName
        activeAutoConnectMode = autoConnectOnIgnition
        currentAttemptCount = 0

        val resolvedDevice = resolveBluetoothDevice(adapter, address)
        val devType = try { resolvedDevice?.type ?: BluetoothDevice.DEVICE_TYPE_UNKNOWN } catch (_: Exception) {
            BluetoothDevice.DEVICE_TYPE_UNKNOWN
        }
        if (!autoConnectOnIgnition && devType == BluetoothDevice.DEVICE_TYPE_CLASSIC && resolvedDevice != null) {
            classicSppTriedThisSession = true
            attemptClassicSppConnect(
                address = address,
                fallbackName = fallbackName,
                fallbackToBleOnFailure = true
            )
            return
        }

        attemptGattConnect(
            address = address,
            fallbackName = fallbackName,
            autoConnectOnIgnition = autoConnectOnIgnition,
            attemptNumber = 1
        )
    }

    /**
     * Checks whether a BluetoothGatt callback belongs to the active connection session.
     * Atomically adopts `activeGatt` if Android fired `onConnectionStateChange` synchronously
     * on a Binder thread before `connectGatt()` returned on Main — preventing self-closing races.
     */
    private fun isCurrentSession(sessionId: Long, gatt: BluetoothGatt): Boolean {
        synchronized(gattLock) {
            if (sessionId != activeSessionId) return false
            if (activeGatt == null) {
                activeGatt = gatt
            }
            return activeGatt === gatt
        }
    }

    @SuppressLint("MissingPermission")
    private fun attemptGattConnect(
        address: String,
        fallbackName: String,
        autoConnectOnIgnition: Boolean,
        attemptNumber: Int
    ) {
        val adapter = bluetoothAdapter ?: return
        currentAttemptCount = attemptNumber

        val device = resolveBluetoothDevice(adapter, address)
        if (device == null) {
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
        val deviceType = try { device.type } catch (_: Exception) { BluetoothDevice.DEVICE_TYPE_UNKNOWN }
        val deviceTypeLabel = BleConnectionSupport.formatDeviceType(deviceType)
        val bondState = try { device.bondState } catch (_: Exception) { BluetoothDevice.BOND_NONE }
        val bondLabel = formatBondState(bondState)
        val osGattState = try {
            bluetoothManager?.getConnectionState(device, BluetoothProfile.GATT) ?: BluetoothProfile.STATE_DISCONNECTED
        } catch (_: Exception) {
            BluetoothProfile.STATE_DISCONNECTED
        }
        val strategy = BleConnectionSupport.chooseConnectStrategy(
            attemptNumber = attemptNumber,
            deviceType = deviceType,
            autoConnectOnIgnition = autoConnectOnIgnition
        )

        val prevJob = connectJob
        connectJob = scope.launch {
            prevJob?.cancel()
            // Synchronously stop scan, cancel classic discovery & close old GATT/SPP on Main thread FIRST
            stopScanOnMain(updateState = false)
            disconnectInternal(updateState = false, keepAutoReconnect = false)

            // Mandatory radio settle delay prevents Android GATT 133 / 62 after scan stop / close
            delay(strategy.settleDelayMs)

            // Allocate a fresh monotonic session ID AFTER old links are closed
            val sessionId = connectSessionGen.incrementAndGet()
            synchronized(gattLock) {
                activeSessionId = sessionId
                activeGatt = null
            }

            serviceDiscoveryTriggered.set(false)
            _state.update {
                it.copy(
                    status = if (autoConnectOnIgnition) BleConnectionStatus.WAITING_FOR_BIKE else BleConnectionStatus.CONNECTING,
                    connectedDeviceName = resolvedName,
                    connectedDeviceAddress = address,
                    connectionAttempt = attemptNumber,
                    bondStateLabel = bondLabel,
                    lastGattErrorCode = null,
                    statusMessage = when {
                        autoConnectOnIgnition ->
                            "Listening for $resolvedName — auto-connects when bike ignition turns ON"
                        attemptNumber == 1 ->
                            "Connecting to $resolvedName (${strategy.modeLabel} ${strategy.transportLabel})…"
                        else ->
                            "Retrying $resolvedName — ${strategy.modeLabel} ${strategy.transportLabel} (${attemptNumber}/${BleConnectionSupport.MAX_CONNECT_ATTEMPTS})…"
                    }
                )
            }

            val fromLiveScan = cachedDevices.containsKey(address.uppercase())
            val osTag = if (osGattState == BluetoothProfile.STATE_CONNECTED) ", osGatt=CONNECTED" else ""
            appendDiagnostic(
                "Attempt $attemptNumber/${BleConnectionSupport.MAX_CONNECT_ATTEMPTS} → $resolvedName " +
                    "($address, type=$deviceTypeLabel, ${strategy.modeLabel}/${strategy.transportLabel}, " +
                    "handle=${if (fromLiveScan) "live" else "remote"}, $bondLabel$osTag)"
            )

            val sessionCallback = createGattCallback(sessionId)

            val gatt: BluetoothGatt? = withContext(Dispatchers.Main.immediate) {
                try {
                    val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        device.connectGatt(
                            appContext,
                            strategy.autoConnect,
                            sessionCallback,
                            strategy.transport
                        )
                    } else {
                        device.connectGatt(
                            appContext,
                            strategy.autoConnect,
                            sessionCallback
                        )
                    }
                    synchronized(gattLock) {
                        if (activeSessionId == sessionId && created != null) {
                            activeGatt = created
                        }
                    }
                    created
                } catch (_: SecurityException) {
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.PERMISSION_REQUIRED,
                            statusMessage = "Bluetooth Connect permission required"
                        )
                    }
                    null
                } catch (e: Exception) {
                    appendDiagnostic("connectGatt threw ${e.localizedMessage}", isError = true)
                    null
                }
            }

            if (gatt == null) {
                if (_state.value.status != BleConnectionStatus.PERMISSION_REQUIRED) {
                    appendDiagnostic("connectGatt() returned null on attempt $attemptNumber", isError = true)
                    handleRetryOrFail(
                        sessionId = sessionId,
                        statusCode = 133,
                        reason = "Bluetooth stack rejected connection (null GATT) — toggle Bluetooth and retry"
                    )
                }
                return@launch
            }

            if (!autoConnectOnIgnition && strategy.timeoutMs > 0L) {
                startConnectionTimeout(
                    sessionId = sessionId,
                    timeoutMs = strategy.timeoutMs,
                    reason = "Connection timed out — ensure bike ignition is ON, close official Royal Enfield app, or tap Pair (PIN)."
                )
            }
        }
    }

    /**
     * Public-SDK Bluetooth Classic RFCOMM / Serial Port Profile (SPP) fallback for
     * Classic or Dual-Mode Tripper / navigation displays when BLE GATT is unavailable.
     * Uses only standard Android SDK APIs (zero hidden reflection, Play Protect compliant).
     */
    @SuppressLint("MissingPermission")
    private fun attemptClassicSppConnect(
        address: String,
        fallbackName: String,
        fallbackToBleOnFailure: Boolean
    ) {
        val adapter = bluetoothAdapter ?: return
        val device = resolveBluetoothDevice(adapter, address) ?: return
        val resolvedName = try {
            device.name?.takeIf { it.isNotBlank() } ?: fallbackName
        } catch (_: SecurityException) {
            fallbackName
        }
        activeTargetName = resolvedName

        connectJob?.cancel()
        connectJob = scope.launch {
            stopScanOnMain(updateState = false)
            disconnectInternal(updateState = false, keepAutoReconnect = false)
            delay(350L)

            val sessionId = connectSessionGen.incrementAndGet()
            synchronized(gattLock) {
                activeSessionId = sessionId
                activeGatt = null
            }

            val bondLabel = try { formatBondState(device.bondState) } catch (_: Exception) { "Unknown" }
            _state.update {
                it.copy(
                    status = BleConnectionStatus.CONNECTING,
                    connectedDeviceName = resolvedName,
                    connectedDeviceAddress = address,
                    bondStateLabel = bondLabel,
                    statusMessage = "Connecting to $resolvedName via Classic Bluetooth SPP…"
                )
            }
            appendDiagnostic("Attempting Bluetooth Classic SPP/RFCOMM socket → $resolvedName ($address, $bondLabel)")

            val socket: BluetoothSocket? = try {
                val secure = runCatching {
                    val s = device.createRfcommSocketToServiceRecord(BleConnectionSupport.SPP_UUID)
                    connectRfcommSocketWithTimeout(s, 10_000L)
                }.getOrNull()

                secure ?: runCatching {
                    appendDiagnostic("Secure SPP refused — retrying Insecure RFCOMM SPP…")
                    val s = device.createInsecureRfcommSocketToServiceRecord(BleConnectionSupport.SPP_UUID)
                    connectRfcommSocketWithTimeout(s, 10_000L)
                }.getOrNull()
            } catch (e: Exception) {
                appendDiagnostic("Classic SPP exception: ${e.localizedMessage}", isError = true)
                null
            }

            if (activeSessionId != sessionId) {
                runCatching { socket?.close() }
                return@launch
            }

            if (socket != null && socket.isConnected) {
                activeRfcommSocket = socket
                activeRfcommOut = runCatching { socket.outputStream }.getOrNull()
                appendDiagnostic("Connected via Bluetooth Classic SPP (00001101)!")
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.CONNECTED,
                        activeServiceUuid = "RFCOMM-SPP",
                        activeCharacteristicUuid = BleConnectionSupport.SPP_UUID.toString(),
                        bondStateLabel = bondLabel,
                        lastGattErrorCode = null,
                        statusMessage = "Synced via Bluetooth SPP · $resolvedName"
                    )
                }
                refreshBondedDevices()
                startRfcommMonitor(socket, sessionId)
            } else {
                appendDiagnostic("Classic SPP socket could not connect", isError = true)
                if (fallbackToBleOnFailure && !userManuallyDisconnected) {
                    appendDiagnostic("Falling back from Classic SPP to BLE GATT LE strategy…")
                    attemptGattConnect(
                        address = address,
                        fallbackName = resolvedName,
                        autoConnectOnIgnition = false,
                        attemptNumber = 1
                    )
                } else {
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.ERROR,
                            lastGattErrorCode = 133,
                            statusMessage = "Could not link over BLE or Classic SPP. Force-close official Royal Enfield app, unpair stale RE_DISP in Bluetooth Settings, and tap Pair (PIN)."
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun connectRfcommSocketWithTimeout(
        socket: BluetoothSocket,
        timeoutMs: Long
    ): BluetoothSocket? {
        val result = CompletableDeferred<Boolean>()
        val worker = scope.launch(Dispatchers.IO) {
            try {
                socket.connect()
                result.complete(true)
            } catch (_: Exception) {
                result.complete(false)
            }
        }
        val connected = try {
            withTimeoutOrNull(timeoutMs) { result.await() } == true
        } finally {
            if (!socket.isConnected) {
                runCatching { socket.close() }
                worker.cancel()
            }
        }
        return if (connected && socket.isConnected) socket else {
            runCatching { socket.close() }
            null
        }
    }

    private fun startRfcommMonitor(socket: BluetoothSocket, sessionId: Long) {
        rfcommMonitorJob?.cancel()
        rfcommMonitorJob = scope.launch {
            try {
                val input = socket.inputStream
                val buf = ByteArray(128)
                while (activeSessionId == sessionId && socket.isConnected) {
                    val read = input.read(buf)
                    if (read < 0) break
                }
            } catch (_: Exception) {
            }
            if (activeSessionId == sessionId && _state.value.isConnected) {
                appendDiagnostic("Classic SPP link closed by remote device")
                val shouldAutoReconnect = autoReconnectEnabled && savedAddress.isNotBlank() && !userManuallyDisconnected
                disconnectInternal(updateState = true, keepAutoReconnect = shouldAutoReconnect)
                if (shouldAutoReconnect) armAutoReconnectForIgnition()
            }
        }
    }

    private fun startConnectionTimeout(sessionId: Long, timeoutMs: Long, reason: String) {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = scope.launch {
            delay(timeoutMs)
            if (activeSessionId != sessionId) return@launch
            val cur = _state.value.status
            if (cur == BleConnectionStatus.CONNECTING || cur == BleConnectionStatus.DISCOVERING_SERVICES) {
                appendDiagnostic("Timed out in $cur after ${timeoutMs / 1000}s (attempt $currentAttemptCount)", isError = true)
                handleRetryOrFail(sessionId = sessionId, statusCode = 8, reason = reason)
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
                status = BleConnectionStatus.CONNECTED,
                activeServiceUuid = serviceUuidStr,
                activeCharacteristicUuid = charUuidStr,
                statusMessage = "Synced · TX channel ${charUuidStr.take(8)}…"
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
        bondWatchdogJob?.cancel()
        postConnectSetupJob?.cancel()
        scope.launch {
            disconnectInternal(updateState = true, keepAutoReconnect = false)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun disconnectInternal(updateState: Boolean, keepAutoReconnect: Boolean) {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
        postConnectSetupJob?.cancel()
        postConnectSetupJob = null
        rfcommMonitorJob?.cancel()
        rfcommMonitorJob = null
        rssiPollJob?.cancel()
        rssiPollJob = null
        batteryPollJob?.cancel()
        batteryPollJob = null
        reDispKeepaliveJob?.cancel()
        reDispKeepaliveJob = null
        isReDispSession = false
        forceShowPinOnReDisp = false
        lastReDispNavFrame = null
        lastReDispTxMs = 0L
        isReDispCallAlertActive = false
        pendingMtuOp?.cancel()
        pendingMtuOp = null
        pendingDescriptorOp?.cancel()
        pendingDescriptorOp = null
        pendingReadOp?.cancel()
        pendingReadOp = null
        pendingWriteOp?.cancel()
        pendingWriteOp = null
        txCharacteristic = null
        batteryCharacteristic = null
        telemetryNotifyCharacteristic = null

        val rfcomm = activeRfcommSocket
        activeRfcommSocket = null
        activeRfcommOut = null
        if (rfcomm != null) {
            runCatching { rfcomm.close() }
        }

        val gatt = synchronized(gattLock) {
            activeSessionId = connectSessionGen.incrementAndGet()
            val prev = activeGatt
            activeGatt = null
            prev
        }
        if (gatt != null && hasBleScanPermissions()) {
            withContext(Dispatchers.Main.immediate) {
                runCatching { gatt.disconnect() }
            }
            // Allow BLE controller to emit LL_TERMINATE_IND before releasing handle
            // so the Tripper Pod immediately drops the old link and resumes advertising.
            delay(180L)
            withContext(Dispatchers.Main.immediate) {
                runCatching { gatt.close() }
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
                    podFirmwareRevision = null,
                    podManufacturer = null,
                    podModelNumber = null,
                    isReDispProtocol = false,
                    awaitingPodPin = false,
                    lastPodAckHex = null,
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
        scope.launch { readCharacteristicSuspending(gatt, batChar) }
        return true
    }

    fun setUse24HourClock(enabled: Boolean) {
        use24HourClock = enabled
    }

    fun submitPodPin(pinRaw: String): Boolean {
        val frame = TripperReDispProtocol.encodePinSubmitFrame(pinRaw) ?: return false
        val ok = writeFrame(frame, "RE_DISP · Submit PIN (0x20 ASCII)")
        if (ok) {
            appendDiagnostic("Submitted ASCII PIN frame (0x20) over 01FF0101 — waiting for Pod AUTH reply")
            lastReDispTxMs = System.currentTimeMillis()
            _state.update {
                it.copy(
                    awaitingPodPin = false,
                    statusMessage = "PIN sent — waiting for Tripper Pod confirmation…"
                )
            }
        }
        return ok
    }

    fun requestShowPin(): Boolean {
        val frame = TripperReDispProtocol.encodeShowPinFrame()
        val ok = writeFrame(frame, "RE_DISP · Show PIN (0x21 0x01)")
        if (ok) {
            appendDiagnostic("Sent Show-PIN (21 01) over 01FF0101 — check Pod screen for 6-digit code")
            val gatt = activeGatt
            scope.launch {
                delay(TripperReDispProtocol.HANDSHAKE_PIN_PROMPT_DELAY_MS)
                if (isReDispSession && (gatt == null || activeGatt === gatt) && _state.value.isConnected) {
                    _state.update {
                        it.copy(
                            awaitingPodPin = true,
                            statusMessage = "Check Tripper Pod screen for 6-digit PIN and enter it below"
                        )
                    }
                }
            }
        }
        return ok
    }

    fun dismissPodPinPrompt() {
        _state.update { it.copy(awaitingPodPin = false) }
    }

    fun sendNavigationFrame(
        displayState: PodDisplayState,
        useImperial: Boolean,
        etaMode: EtaDisplayMode,
        nightMode: NightDisplayMode,
        isPhoneLowBattery: Boolean = false,
        use24HourClock: Boolean = this.use24HourClock
    ): Boolean {
        if (isReDispSession) {
            val payload = TripperReDispProtocol.encodeNavFrame(
                state = displayState,
                useImperial = useImperial,
                etaMode = etaMode,
                nightMode = nightMode,
                use24HourClock = use24HourClock
            )
            lastReDispNavFrame = payload
            lastReDispTxMs = System.currentTimeMillis()
            val label = "RE_DISP NAV · ${displayState.primaryManeuver.shortLabel} (${displayState.distanceToTurnMeters.toInt()}m)"
            return writeFrame(payload, label)
        }
        val maxPayload = (_state.value.negotiatedMtu - 3).coerceIn(20, 128)
        val payload = TripperProtocolEncoder.encodeNavigationFrame(
            state = displayState,
            useImperial = useImperial,
            etaMode = etaMode,
            nightMode = nightMode,
            maxPayloadBytes = maxPayload,
            isPhoneLowBattery = isPhoneLowBattery,
            use24HourClock = use24HourClock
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
        if (isReDispSession) {
            val isNight = nightMode == NightDisplayMode.STEALTH_NIGHT ||
                nightMode == NightDisplayMode.COCKPIT_DARK
            val payload = TripperReDispProtocol.encodeCompassFrame(azimuthDegrees, isNight)
            lastReDispNavFrame = payload
            lastReDispTxMs = System.currentTimeMillis()
            return writeFrame(payload, "RE_DISP COMPASS · ${azimuthDegrees.toInt()}° $cardinal")
        }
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
        gattServerManager.notifyCurrentTime(activeTargetAddress)
        if (isReDispSession) {
            val payload = TripperReDispProtocol.encodeSetTimeFrame(
                hour24 = hour24,
                minute = minute,
                is24h = use24HourClock
            )
            return writeFrame(payload, "RE_DISP CLOCK · %02d:%02d (0x50)".format(hour24, minute))
        }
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
        if (isReDispSession) {
            isReDispCallAlertActive = isActive
            lastReDispTxMs = System.currentTimeMillis()
            return if (isActive) {
                val payload = TripperReDispProtocol.encodeCallIconKeepaliveFrame()
                writeFrame(payload, "RE_DISP CALL ICON · $callerName (0x40 0x05)")
            } else {
                val restore = lastReDispNavFrame ?: TripperReDispProtocol.encodeStopNavFrame()
                writeFrame(restore, "RE_DISP CALL · Cleared")
            }
        }
        val payload = TripperProtocolEncoder.encodeCallAlertFrame(callerName, isActive)
        val label = if (isActive) "CALL HUD · $callerName" else "CALL HUD · Cleared"
        return writeFrame(payload, label)
    }

    fun sendClearFrame(): Boolean {
        if (isReDispSession) {
            lastReDispNavFrame = null
            isReDispCallAlertActive = false
            lastReDispTxMs = System.currentTimeMillis()
            return writeFrame(TripperReDispProtocol.encodeStopNavFrame(), "RE_DISP · Stop Nav (PKT_STOP_NAV)")
        }
        val payload = TripperProtocolEncoder.encodeClearFrame()
        return writeFrame(payload, "STANDBY · Clear Nav")
    }

    private fun startWritePump() {
        writePumpJob?.cancel()
        writePumpJob = scope.launch {
            for (job in writeChannel) {
                if (activeGatt !== job.gatt || !_state.value.isConnected || !hasBleScanPermissions()) {
                    continue
                }
                executeSerializedWrite(job.gatt, job.characteristic, job.payload)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun executeSerializedWrite(
        gatt: BluetoothGatt,
        char: BluetoothGattCharacteristic,
        payload: ByteArray
    ) {
        gattOpMutex.withLock {
            if (activeGatt !== gatt || !_state.value.isConnected || !hasBleScanPermissions()) return
            val supportsWriteWithResp =
                (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
            val supportsNoResp =
                (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            val useWriteWithResp = if (isReDispSession) {
                supportsWriteWithResp
            } else {
                !supportsNoResp
            }
            val writeType = if (useWriteWithResp) {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            }

            // Split payloads that exceed the negotiated ATT ceiling so writes never truncate at MTU 23
            val maxChunkBytes = (_state.value.negotiatedMtu - 3).coerceAtLeast(20)
            val chunks = BleConnectionSupport.chunkPayloadForMtu(payload, maxChunkBytes)
            for (chunk in chunks) {
                if (activeGatt !== gatt || !_state.value.isConnected || !hasBleScanPermissions()) return
                val deferred = CompletableDeferred<Int>()
                pendingWriteOp = deferred
                val initiated = withContext(Dispatchers.Main.immediate) {
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            gatt.writeCharacteristic(char, chunk, writeType) == BluetoothStatusCodes.SUCCESS
                        } else {
                            @Suppress("DEPRECATION")
                            char.writeType = writeType
                            @Suppress("DEPRECATION")
                            char.value = chunk
                            @Suppress("DEPRECATION")
                            gatt.writeCharacteristic(char)
                        }
                    } catch (_: Exception) {
                        false
                    }
                }
                try {
                    if (initiated) {
                        if (useWriteWithResp) {
                            val writeStatus = withTimeoutOrNull(GATT_OP_TIMEOUT_MS) { deferred.await() }
                            if (writeStatus == null) {
                                appendDiagnostic(
                                    "GATT write timed out — no response from Pod after ${GATT_OP_TIMEOUT_MS}ms",
                                    isError = true
                                )
                            } else if (writeStatus != BluetoothGatt.GATT_SUCCESS) {
                                appendDiagnostic(
                                    "GATT write failed: status=$writeStatus (${TripperProtocolEncoder.describeGattStatus(writeStatus)})",
                                    isError = true
                                )
                            }
                            if (isReDispSession) {
                                delay(TripperReDispProtocol.WRITE_DELAY_MS)
                            }
                        } else {
                            // Pacing prevents buffer overflow on embedded BLE UART chips
                            delay(if (isReDispSession) TripperReDispProtocol.WRITE_DELAY_MS else 35L)
                        }
                    } else {
                        break
                    }
                } finally {
                    if (pendingWriteOp === deferred) pendingWriteOp = null
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeFrame(payload: ByteArray, label: String): Boolean {
        val rfcommOut = activeRfcommOut
        val rfcommConnected = activeRfcommSocket?.isConnected == true
        val gatt = activeGatt
        val char = txCharacteristic
        val queued = when {
            rfcommOut != null && rfcommConnected && _state.value.isConnected -> {
                scope.launch {
                    gattOpMutex.withLock {
                        runCatching {
                            rfcommOut.write(payload)
                            rfcommOut.flush()
                        }
                    }
                }
                true
            }
            gatt != null && char != null && _state.value.isConnected && hasBleScanPermissions() -> {
                writeChannel.trySend(QueuedGattWrite(gatt, char, payload)).isSuccess
            }
            else -> false
        }

        val now = System.currentTimeMillis()
        val entry = BlePacketLog(
            id = packetIdGen.getAndIncrement(),
            timestampMs = now,
            label = label,
            hexPayload = TripperProtocolEncoder.toHexString(payload),
            byteCount = payload.size,
            deliveredOverBle = queued
        )

        _state.update { prev ->
            prev.copy(
                packetsTransmitted = if (queued) prev.packetsTransmitted + 1 else prev.packetsTransmitted,
                lastSyncTimestampMs = if (queued) now else prev.lastSyncTimestampMs,
                packetHistory = (listOf(entry) + prev.packetHistory).take(MAX_LOG_ENTRIES)
            )
        }
        return queued
    }

    private val leScanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return
            // CRITICAL: cache the live BluetoothDevice object so its BLE Public/Random address type is preserved!
            cachedDevices[address.uppercase()] = device

            val name = result.scanRecord?.deviceName
                ?: try { device.name } catch (_: SecurityException) { null }
                ?: ""

            val serviceUuids = result.scanRecord?.serviceUuids
                ?.map { it.uuid.toString().lowercase() }
                .orEmpty()

            val isBonded = try { device.bondState == BluetoothDevice.BOND_BONDED } catch (_: Exception) { false }
            val devType = try { device.type } catch (_: Exception) { BluetoothDevice.DEVICE_TYPE_LE }
            val isReDispAdv = serviceUuids.any { TripperReDispProtocol.isReDispServiceUuid(it) } ||
                BleConnectionSupport.isReDispName(name)
            if (isReDispAdv) {
                knownReDispAddresses.add(address.uppercase())
            }
            val isLikelyTripper = isReDispAdv ||
                isLikelyTripperDevice(name, serviceUuids) ||
                address.equals(savedAddress, ignoreCase = true)

            if (!showAllDevices && name.isBlank() && !isLikelyTripper && !isBonded) return

            if (isLikelyTripper && loggedScanAddresses.add(address.uppercase())) {
                val mfgData = result.scanRecord?.manufacturerSpecificData
                val mfgSummary = buildString {
                    if (mfgData != null && mfgData.size() > 0) {
                        for (i in 0 until mfgData.size()) {
                            val id = mfgData.keyAt(i)
                            val bytes = mfgData.valueAt(i)
                            if (isNotEmpty()) append(",")
                            append("0x%04X:".format(id))
                            append(bytes?.take(8)?.joinToString("") { "%02X".format(it.toInt() and 0xFF) }.orEmpty())
                        }
                    }
                }
                appendDiagnostic(
                    BleConnectionSupport.formatScanMetadata(
                        name = name.ifBlank { "Unnamed" },
                        address = address,
                        rssi = result.rssi,
                        deviceType = devType,
                        isBonded = isBonded,
                        serviceUuids = serviceUuids,
                        manufacturerSummary = mfgSummary
                    )
                )
            }

            val entry = ScannedPodDevice(
                name = name.ifBlank { "Unnamed BLE Device" },
                address = address,
                rssi = result.rssi,
                isLikelyTripper = isLikelyTripper,
                advertisedServiceUuids = serviceUuids,
                isBonded = isBonded,
                deviceTypeLabel = BleConnectionSupport.formatDeviceType(devType),
                lastSeenMs = System.currentTimeMillis()
            )
            discoveredMap[address] = entry
            publishDiscoveredDevices()

            // Instant Quick-Connect when the rider's saved Tripper Pod advertises during a scan
            if (autoReconnectEnabled &&
                !userManuallyDisconnected &&
                savedAddress.isNotBlank() &&
                address.equals(savedAddress, ignoreCase = true) &&
                _state.value.status == BleConnectionStatus.SCANNING
            ) {
                appendDiagnostic("Saved Pod ${entry.name} detected during scan — quick-connecting…")
                connectToDevice(address, entry.name, autoConnectOnIgnition = false)
            }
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
        if (advertisedUuids.any { TripperReDispProtocol.isReDispServiceUuid(it) }) return true
        if (isLikelyTripperName(name)) return true
        val targetUuids = buildSet {
            add(TripperReDispProtocol.SERVICE_UUID.toString().lowercase())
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

    /**
     * Runs discoverServices() FIRST after STATE_CONNECTED (with a clean 600ms settle delay).
     * Never blocks service discovery on requestMtu() or requestConnectionPriority(), which can
     * cause embedded automotive BLE pods to reject or stall the initial handshake.
     */
    @SuppressLint("MissingPermission")
    private fun scheduleServiceDiscovery(
        gatt: BluetoothGatt,
        sessionId: Long,
        delayMs: Long = POST_CONNECT_DISCOVERY_DELAY_MS
    ) {
        if (!serviceDiscoveryTriggered.compareAndSet(false, true)) return
        scope.launch {
            delay(delayMs)
            if (!isCurrentSession(sessionId, gatt)) return@launch

            startConnectionTimeout(
                sessionId = sessionId,
                timeoutMs = SERVICE_DISCOVERY_TIMEOUT_MS,
                reason = "Connected to Pod, but GATT service discovery timed out. Close official RE app or tap Pair (PIN)."
            )

            var ok = withContext(Dispatchers.Main.immediate) {
                try {
                    gatt.discoverServices()
                } catch (e: Exception) {
                    appendDiagnostic("discoverServices threw ${e.localizedMessage}", isError = true)
                    false
                }
            }
            if (!ok && isCurrentSession(sessionId, gatt)) {
                delay(500L)
                ok = withContext(Dispatchers.Main.immediate) {
                    runCatching { gatt.discoverServices() }.getOrDefault(false)
                }
            }
            if (ok) {
                appendDiagnostic("Discovering Tripper Pod GATT services…")
            } else {
                appendDiagnostic("discoverServices() returned false", isError = true)
                handleRetryOrFail(sessionId, 133, "GATT service discovery could not start (GATT 133)")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleRetryOrFail(sessionId: Long, statusCode: Int, reason: String) {
        // Atomically claim this session transition so concurrent timeout + callback cannot double-retry
        val claimed = synchronized(gattLock) {
            if (sessionId != activeSessionId) {
                false
            } else {
                activeSessionId = connectSessionGen.incrementAndGet()
                true
            }
        }
        if (!claimed) return
        val targetAddr = activeTargetAddress
        val adapter = bluetoothAdapter
        val device = if (adapter != null && targetAddr != null) resolveBluetoothDevice(adapter, targetAddr) else null
        val isBonded = try { device?.bondState == BluetoothDevice.BOND_BONDED } catch (_: Exception) { false }
        val deviceType = try { device?.type ?: BluetoothDevice.DEVICE_TYPE_UNKNOWN } catch (_: Exception) {
            BluetoothDevice.DEVICE_TYPE_UNKNOWN
        }
        val hasSppUuid = try {
            device?.uuids?.any { it.uuid == BleConnectionSupport.SPP_UUID } == true
        } catch (_: Exception) {
            false
        }
        val isLikelyTripper = isLikelyTripperName(activeTargetName) ||
            (targetAddr != null && targetAddr.equals(savedAddress, ignoreCase = true))

        // 1. If the Pod requires auth/encryption OR an unbonded Tripper Pod dropped the link,
        //    flag SMP pairing so the next LE connection immediately triggers createBond() OVER LE
        //    (never blindly calling createBond() while disconnected).
        val isKnownReDisp = isReDispSession ||
            (targetAddr != null && knownReDispAddresses.contains(targetAddr.uppercase())) ||
            BleConnectionSupport.isReDispName(activeTargetName)
        val shouldTriggerOsBond = if (isKnownReDisp) {
            !autoBondTriedThisSession && BleConnectionSupport.isBondingRequiredError(statusCode)
        } else {
            BleConnectionSupport.shouldAutoTriggerBond(
                status = statusCode,
                isBonded = isBonded,
                isLikelyTripper = isLikelyTripper,
                alreadyTriedBond = autoBondTriedThisSession
            )
        }
        if (!userManuallyDisconnected && targetAddr != null && shouldTriggerOsBond) {
            appendDiagnostic("GATT $statusCode on ${if (isBonded) "bonded" else "unpaired"} Pod — reconnecting over LE to trigger 6-digit PIN")
            autoBondTriedThisSession = true
            requestBondOnConnected = true
            val nextAttempt = (currentAttemptCount + 1).coerceAtMost(BleConnectionSupport.MAX_CONNECT_ATTEMPTS)
            attemptGattConnect(
                address = targetAddr,
                fallbackName = activeTargetName,
                autoConnectOnIgnition = false,
                attemptNumber = nextAttempt
            )
            return
        }

        // 2. Escalate through BLE GATT connection strategies (Direct LE -> Auto-Sync LE -> Dual-Fallback AUTO)
        val canRetry = !userManuallyDisconnected &&
            !activeAutoConnectMode &&
            targetAddr != null &&
            currentAttemptCount < BleConnectionSupport.MAX_CONNECT_ATTEMPTS &&
            BleConnectionSupport.isRetryableGattError(statusCode)

        if (canRetry) {
            val retryAddr = targetAddr ?: return
            val nextAttempt = currentAttemptCount + 1
            val backoffMs = 600L * nextAttempt
            appendDiagnostic(
                "Transient GATT $statusCode — escalating to strategy $nextAttempt/${BleConnectionSupport.MAX_CONNECT_ATTEMPTS} in ${backoffMs}ms"
            )
            _state.update {
                it.copy(
                    status = BleConnectionStatus.CONNECTING,
                    connectionAttempt = nextAttempt,
                    lastGattErrorCode = statusCode,
                    statusMessage = "GATT $statusCode — switching BLE mode & retrying ($nextAttempt/${BleConnectionSupport.MAX_CONNECT_ATTEMPTS})…"
                )
            }
            val prevJob = connectJob
            connectJob = scope.launch {
                prevJob?.cancel()
                disconnectInternal(updateState = false, keepAutoReconnect = false)
                delay(backoffMs)
                attemptGattConnect(
                    address = retryAddr,
                    fallbackName = activeTargetName,
                    autoConnectOnIgnition = false,
                    attemptNumber = nextAttempt
                )
            }
            return
        }

        // 3. Final fallback: if Classic or Dual-Mode bonded Tripper Pod failed all BLE GATT attempts,
        //    try public-SDK Bluetooth Classic RFCOMM / SPP socket once before reporting ERROR.
        if (!userManuallyDisconnected &&
            !activeAutoConnectMode &&
            targetAddr != null &&
            !classicSppTriedThisSession &&
            BleConnectionSupport.shouldTryClassicSppFallback(
                deviceType = deviceType,
                isBonded = isBonded,
                isLikelyTripper = isLikelyTripper,
                hasSppUuid = hasSppUuid
            )
        ) {
            classicSppTriedThisSession = true
            appendDiagnostic("BLE GATT attempts exhausted (last=$statusCode) — trying Classic Bluetooth SPP fallback…")
            attemptClassicSppConnect(
                address = targetAddr,
                fallbackName = activeTargetName,
                fallbackToBleOnFailure = false
            )
            return
        }

        scope.launch {
            disconnectInternal(updateState = false, keepAutoReconnect = false)
            _state.update {
                it.copy(
                    status = BleConnectionStatus.ERROR,
                    lastGattErrorCode = statusCode,
                    statusMessage = reason
                )
            }
        }
    }

    private fun createGattCallback(sessionId: Long): BluetoothGattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (!isCurrentSession(sessionId, gatt)) {
                mainHandler.post { runCatching { gatt.close() } }
                return
            }

            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connectTimeoutJob?.cancel()
                val bondState = try { gatt.device.bondState } catch (_: Exception) { BluetoothDevice.BOND_NONE }
                appendDiagnostic("BLE GATT link connected (status=0, bond=${formatBondState(bondState)})")

                if (bondState == BluetoothDevice.BOND_BONDING) {
                    waitingForBondBeforeDiscovery = true
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.BONDING,
                            bondStateLabel = formatBondState(bondState),
                            statusMessage = "Connected — finish entering 6-digit Pod PIN…"
                        )
                    }
                    startBondWatchdog(gatt.device)
                } else if (requestBondOnConnected && bondState == BluetoothDevice.BOND_NONE) {
                    requestBondOnConnected = false
                    waitingForBondBeforeDiscovery = true
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.BONDING,
                            bondStateLabel = "Pairing (PIN)…",
                            statusMessage = "LE link open — requesting 6-digit PIN from Tripper Pod…"
                        )
                    }
                    scope.launch {
                        delay(350L) // Let BLE link settle before initiating SMP pairing
                        if (!isCurrentSession(sessionId, gatt)) return@launch
                        val started = withContext(Dispatchers.Main.immediate) {
                            runCatching { gatt.device.createBond() }.getOrDefault(false)
                        }
                        if (started) {
                            appendDiagnostic("Sent BLE SMP pairing request over active LE link — check Pod screen for PIN")
                            startBondWatchdog(gatt.device, fallbackGatt = gatt, sessionId = sessionId)
                        } else {
                            waitingForBondBeforeDiscovery = false
                            appendDiagnostic("createBond() returned false on LE link — proceeding to GATT service discovery")
                            _state.update {
                                it.copy(
                                    status = BleConnectionStatus.DISCOVERING_SERVICES,
                                    statusMessage = "Link established — discovering Tripper Pod services…"
                                )
                            }
                            scheduleServiceDiscovery(gatt, sessionId)
                        }
                    }
                } else {
                    requestBondOnConnected = false
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.DISCOVERING_SERVICES,
                            bondStateLabel = formatBondState(bondState),
                            statusMessage = "Link established — discovering Tripper Pod services…"
                        )
                    }
                    scheduleServiceDiscovery(gatt, sessionId)
                }
                return
            }

            val wasConnected = _state.value.isConnected
            val detail = TripperProtocolEncoder.describeGattStatus(status)
            appendDiagnostic("GATT state=$newState status=$status ($detail)", isError = status != BluetoothGatt.GATT_SUCCESS)

            // During active PIN pairing, only wait silently if the OS is genuinely in BOND_BONDING
            // or an ACTION_PAIRING_REQUEST arrived. Otherwise fall through immediately so we don't hang 45s.
            if (waitingForBondBeforeConnect || waitingForBondBeforeDiscovery) {
                val curBond = try { gatt.device.bondState } catch (_: Exception) { BluetoothDevice.BOND_NONE }
                if (curBond == BluetoothDevice.BOND_BONDING || pairingRequestReceivedThisSession) {
                    appendDiagnostic("GATT cycled while PIN bonding is active — waiting up to 6s for bond completion")
                    scope.launch {
                        delay(BOND_DISCONNECT_GRACE_MS)
                        val stillUnbonded = try { gatt.device.bondState != BluetoothDevice.BOND_BONDED } catch (_: Exception) { true }
                        if (stillUnbonded && (waitingForBondBeforeConnect || waitingForBondBeforeDiscovery)) {
                            waitingForBondBeforeConnect = false
                            waitingForBondBeforeDiscovery = false
                            bondWatchdogJob?.cancel()
                            appendDiagnostic("Link dropped during PIN pairing with no bond completed", isError = true)
                            _state.update {
                                it.copy(
                                    status = BleConnectionStatus.ERROR,
                                    lastGattErrorCode = if (status == 0) 19 else status,
                                    statusMessage = "Pod dropped the link during pairing. Turn key OFF 10s → ON, forget old RE_DISP in BT Settings, and tap Pair PIN."
                                )
                            }
                        }
                    }
                    return
                } else {
                    waitingForBondBeforeConnect = false
                    waitingForBondBeforeDiscovery = false
                    bondWatchdogJob?.cancel()
                    appendDiagnostic("Pod disconnected before PIN bonding started — retrying with alternate BLE mode")
                }
            }

            if (!wasConnected && !activeAutoConnectMode) {
                val effectiveCode = if (status == BluetoothGatt.GATT_SUCCESS) 19 else status
                val effectiveDetail = if (status == BluetoothGatt.GATT_SUCCESS) {
                    "Pod closed the connection before setup finished — close official Royal Enfield app or tap Pair (PIN)."
                } else {
                    detail
                }
                handleRetryOrFail(sessionId, effectiveCode, effectiveDetail)
                return
            }

            val shouldAutoReconnect = autoReconnectEnabled && savedAddress.isNotBlank() && !userManuallyDisconnected
            scope.launch {
                disconnectInternal(updateState = true, keepAutoReconnect = shouldAutoReconnect)
                if (shouldAutoReconnect) {
                    armAutoReconnectForIgnition()
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (!isCurrentSession(sessionId, gatt)) return
            pendingMtuOp?.complete(status)
            if (status == BluetoothGatt.GATT_SUCCESS) {
                appendDiagnostic("Negotiated BLE MTU = $mtu bytes")
                _state.update { it.copy(negotiatedMtu = mtu) }
            } else {
                appendDiagnostic("MTU negotiation skipped by Pod (status $status, keeping MTU 23)")
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (!isCurrentSession(sessionId, gatt)) return
            connectTimeoutJob?.cancel()

            if (BleConnectionSupport.isBondingRequiredError(status)) {
                appendDiagnostic("Pod requires encrypted PIN bond (status $status) — triggering pairing")
                waitingForBondBeforeDiscovery = true
                autoBondTriedThisSession = true
                _state.update {
                    it.copy(
                        status = BleConnectionStatus.BONDING,
                        statusMessage = "Tripper Pod requires PIN pairing — enter 6-digit PIN shown on Pod…"
                    )
                }
                mainHandler.post { runCatching { gatt.device.createBond() } }
                startBondWatchdog(gatt.device)
                return
            }

            if (status != BluetoothGatt.GATT_SUCCESS) {
                val detail = TripperProtocolEncoder.describeGattStatus(status)
                appendDiagnostic("Service discovery failed: $detail", isError = true)
                handleRetryOrFail(sessionId, status, "GATT discovery failed: $detail")
                return
            }

            val allChars = collectDiscoveredCharacteristics(gatt)
            val serviceCount = gatt.services.orEmpty().size
            val bondState = try { gatt.device.bondState } catch (_: Exception) { BluetoothDevice.BOND_NONE }
            appendDiagnostic("Discovered $serviceCount services / ${allChars.size} chars (${allChars.count { it.isWritable }} writable)")
            // Log every discovered service & characteristic UUID so Copy Log captures real hardware GATT tables
            gatt.services.orEmpty().take(10).forEach { svc ->
                val charSummary = svc.characteristics.orEmpty().take(6).joinToString(", ") { ch ->
                    val p = ch.properties
                    val flags = buildString {
                        if ((p and BluetoothGattCharacteristic.PROPERTY_READ) != 0) append("R")
                        if ((p and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) append("W")
                        if ((p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) append("N")
                        if ((p and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) append("t")
                        if ((p and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) append("i")
                    }
                    "${ch.uuid.toString().take(8)}[$flags]"
                }
                appendDiagnostic("SVC ${svc.uuid}: $charSummary")
            }

            if (serviceCount == 0) {
                if (bondState == BluetoothDevice.BOND_NONE && !autoBondTriedThisSession) {
                    appendDiagnostic("0 services on unbonded Pod — requesting 6-digit PIN bond")
                    waitingForBondBeforeDiscovery = true
                    autoBondTriedThisSession = true
                    _state.update {
                        it.copy(
                            status = BleConnectionStatus.BONDING,
                            statusMessage = "Pairing required to unlock Tripper services — enter 6-digit PIN…"
                        )
                    }
                    mainHandler.post { runCatching { gatt.device.createBond() } }
                    startBondWatchdog(gatt.device)
                    return
                }
                appendDiagnostic("Zero services returned — retrying with alternate BLE strategy", isError = true)
                handleRetryOrFail(sessionId, 133, "Connected, but Pod returned 0 GATT services (close official RE app or unpair stale bond)")
                return
            }

            val resolvedChar = resolveTxCharacteristic(gatt)
            val reDispMatch = resolvedChar != null && (
                TripperReDispProtocol.isReDispCharUuid(resolvedChar.uuid) ||
                    TripperReDispProtocol.isReDispServiceUuid(resolvedChar.service.uuid)
                )
            isReDispSession = reDispMatch
            txCharacteristic = resolvedChar
            batteryCharacteristic = gatt.getService(TripperProtocolEncoder.BATTERY_SERVICE_UUID)
                ?.getCharacteristic(TripperProtocolEncoder.BATTERY_LEVEL_CHAR_UUID)
            telemetryNotifyCharacteristic = resolveTelemetryNotifyCharacteristic(gatt)

            val bondLabel = formatBondState(bondState)
            if (reDispMatch && resolvedChar != null) {
                appendDiagnostic("Matched native RE_DISP Tripper Pod! TX/Notify=${resolvedChar.uuid} on ${resolvedChar.service.uuid}")
            } else if (resolvedChar != null) {
                appendDiagnostic("Synced! Active TX=${resolvedChar.uuid} on service ${resolvedChar.service.uuid}")
            } else {
                appendDiagnostic("Connected ($serviceCount services) — no standard TX auto-matched; pick one in GATT Inspector")
            }

            _state.update {
                it.copy(
                    status = BleConnectionStatus.CONNECTED,
                    activeServiceUuid = resolvedChar?.service?.uuid?.toString(),
                    activeCharacteristicUuid = resolvedChar?.uuid?.toString(),
                    discoveredCharacteristics = allChars,
                    bondStateLabel = bondLabel,
                    lastGattErrorCode = null,
                    isReDispProtocol = reDispMatch,
                    isBatteryServiceSupported = batteryCharacteristic != null || telemetryNotifyCharacteristic != null,
                    statusMessage = when {
                        reDispMatch -> "RE_DISP linked — running Tripper handshake…"
                        resolvedChar != null -> "Synced with ${it.connectedDeviceName ?: "Tripper Pod"}"
                        else -> "Connected ($serviceCount services) — open Troubleshooter to pick TX channel"
                    }
                )
            }
            refreshBondedDevices()
            runPostConnectSetup(gatt)
            startRssiPolling(gatt)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (!isCurrentSession(sessionId, gatt)) return
            pendingDescriptorOp?.complete(status)
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (!isCurrentSession(sessionId, gatt)) return
            pendingWriteOp?.complete(status)
            if (BleConnectionSupport.isBondingRequiredError(status)) {
                appendDiagnostic("Write requires PIN bond (status $status) — triggering OS pairing", isError = true)
                mainHandler.post { runCatching { gatt.device.createBond() } }
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            if (!isCurrentSession(sessionId, gatt)) return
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
            if (!isCurrentSession(sessionId, gatt)) return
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
            if (!isCurrentSession(sessionId, gatt)) return
            handleIncomingCharacteristicBytes(characteristic.uuid, value)
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (!isCurrentSession(sessionId, gatt)) return
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                characteristic.value?.let { handleIncomingCharacteristicBytes(characteristic.uuid, it) }
            }
        }

        override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
            if (!isCurrentSession(sessionId, gatt)) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                _state.update { it.copy(rssiDbm = rssi) }
            }
        }
    }

    /**
     * Optional post-connect optimization (MTU, balanced priority, Battery/Telemetry notifications).
     * Runs strictly AFTER service discovery & CONNECTED state under gattOpMutex so it can never
     * block or break initial Pod connection.
     */
    @SuppressLint("MissingPermission")
    private fun runPostConnectSetup(gatt: BluetoothGatt) {
        postConnectSetupJob?.cancel()
        batteryPollJob?.cancel()
        postConnectSetupJob = scope.launch {
            delay(350L)
            if (activeGatt !== gatt || !_state.value.isConnected) return@launch

            if (isReDispSession) {
                // Native RE_DISP uses fixed 20-byte frames (fits inside default MTU 23).
                // Enable CCCD on 01FF0101 IMMEDIATELY before any optional MTU/priority/battery
                // requests so older Android 11 stacks (e.g. realme RMX2180) and RE_DISP never stall.
                val notifyChar = telemetryNotifyCharacteristic ?: txCharacteristic
                if (notifyChar != null && hasBleScanPermissions() && activeGatt === gatt) {
                    var notifyStatus = enableNotificationsSuspendingWithStatus(gatt, notifyChar)
                    if (notifyStatus != BluetoothGatt.GATT_SUCCESS && notifyStatus != -1) {
                        appendDiagnostic(
                            "RE_DISP 01FF0101 CCCD attempt 1 failed (status=$notifyStatus) — retrying…",
                            isError = true
                        )
                        delay(250L)
                        if (activeGatt === gatt && _state.value.isConnected && hasBleScanPermissions()) {
                            notifyStatus = enableNotificationsSuspendingWithStatus(gatt, notifyChar)
                        }
                    }
                    appendDiagnostic(
                        "RE_DISP 01FF0101 notify enabled (status=$notifyStatus)",
                        isError = notifyStatus != BluetoothGatt.GATT_SUCCESS
                    )
                } else {
                    appendDiagnostic("RE_DISP 01FF0101 notify characteristic missing!", isError = true)
                }

                if (activeGatt !== gatt || !_state.value.isConnected || txCharacteristic == null) return@launch
                val addr = activeTargetAddress.orEmpty()
                knownReDispAddresses.add(addr.uppercase())
                val isKnown = savedAddress.isNotBlank() && addr.equals(savedAddress, ignoreCase = true)
                val shouldShowPin = forceShowPinOnReDisp || !isKnown
                forceShowPinOnReDisp = false
                delay(TripperReDispProtocol.HANDSHAKE_POST_CCCD_DELAY_MS)
                if (activeGatt !== gatt || !_state.value.isConnected) return@launch
                if (shouldShowPin) {
                    requestShowPin()
                } else {
                    runReDispReadySequence(gatt, includeClose = true)
                }
                startReDispKeepalive(gatt)
                return@launch
            }

            // 1. Optional MTU upgrade (non-fatal if Pod ignores or rejects)
            gattOpMutex.withLock {
                if (activeGatt !== gatt || !hasBleScanPermissions()) return@withLock
                val mtuDeferred = CompletableDeferred<Int>()
                pendingMtuOp = mtuDeferred
                val started = withContext(Dispatchers.Main.immediate) {
                    runCatching { gatt.requestMtu(REQUESTED_MTU) }.getOrDefault(false)
                }
                try {
                    if (started) {
                        withTimeoutOrNull(GATT_OP_TIMEOUT_MS) { mtuDeferred.await() }
                    }
                } finally {
                    if (pendingMtuOp === mtuDeferred) pendingMtuOp = null
                }
            }

            // 2. Balanced connection priority (avoids aggressive interval rejections on automotive pods)
            withContext(Dispatchers.Main.immediate) {
                runCatching { gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED) }
            }
            delay(150L)

            // 3. Battery & Telemetry notifications
            val batChar = batteryCharacteristic
            if (batChar != null && hasBleScanPermissions() && activeGatt === gatt) {
                if ((batChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                    enableNotificationsSuspending(gatt, batChar)
                }
                readCharacteristicSuspending(gatt, batChar)
            }

            val telemetryChar = telemetryNotifyCharacteristic
            if (telemetryChar != null && telemetryChar != batChar && hasBleScanPermissions() && activeGatt === gatt) {
                enableNotificationsSuspendingWithStatus(gatt, telemetryChar)
            }

            // 3b. Read standard Bluetooth SIG Device Information Service (0x180A) for real firmware version
            val devInfoSvc = gatt.getService(TripperProtocolEncoder.DEVICE_INFO_SERVICE_UUID)
            if (devInfoSvc != null && hasBleScanPermissions() && activeGatt === gatt) {
                val infoUuids = listOf(
                    TripperProtocolEncoder.MANUFACTURER_NAME_CHAR_UUID,
                    TripperProtocolEncoder.MODEL_NUMBER_CHAR_UUID,
                    TripperProtocolEncoder.FIRMWARE_REVISION_CHAR_UUID
                )
                for (u in infoUuids) {
                    if (activeGatt !== gatt || !_state.value.isConnected) break
                    val infoChar = devInfoSvc.getCharacteristic(u)
                    if (infoChar != null && (infoChar.properties and BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                        readCharacteristicSuspending(gatt, infoChar)
                    }
                }
            }

            // 4. Safe unbonded read-only / CCCD auth probe ONLY for non-RE_DISP legacy pods.
            //    Native RE_DISP pods handle pairing cleanly via 0x21 0x01 / 0x20 on 01FF0101;
            //    probing other vendor chars right after 21 01 can interrupt the 6-digit PIN dialog.
            val curBond = try { gatt.device.bondState } catch (_: Exception) { BluetoothDevice.BOND_NONE }
            if (!isReDispSession &&
                curBond == BluetoothDevice.BOND_NONE &&
                !authProbeDoneThisSession &&
                isLikelyTripperName(activeTargetName) &&
                activeGatt === gatt &&
                hasBleScanPermissions()
            ) {
                authProbeDoneThisSession = true
                runUnbondedAuthProbe(gatt)
            }

            if (batChar != null) {
                batteryPollJob = scope.launch {
                    while (_state.value.isConnected && activeGatt === gatt) {
                        delay(60_000L)
                        if (_state.value.isConnected && hasBleScanPermissions() && activeGatt === gatt) {
                            readCharacteristicSuspending(gatt, batChar)
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun runUnbondedAuthProbe(gatt: BluetoothGatt) {
        val vendorChars = gatt.services.orEmpty()
            .filterNot { TripperProtocolEncoder.isStandardBluetoothSigInfrastructureService(it.uuid) }
            .flatMap { it.characteristics.orEmpty() }
            .take(6)

        if (vendorChars.isEmpty()) return
        appendDiagnostic("Running safe read/notify auth probe on ${vendorChars.size} vendor char(s)…")

        for (ch in vendorChars) {
            if (activeGatt !== gatt || !_state.value.isConnected) return
            val props = ch.properties
            if ((props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
            ) {
                if (ch.getDescriptor(TripperProtocolEncoder.CCCD_UUID) != null) {
                    val status = enableNotificationsSuspendingWithStatus(gatt, ch)
                    appendDiagnostic("Probe CCCD ${ch.uuid.toString().take(8)} → status=$status")
                    if (BleConnectionSupport.isBondingRequiredError(status)) {
                        triggerBondFromAuthError(gatt, status)
                        return
                    }
                }
            }
            if ((props and BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                val status = readCharacteristicSuspendingWithStatus(gatt, ch)
                appendDiagnostic("Probe READ ${ch.uuid.toString().take(8)} → status=$status")
                if (BleConnectionSupport.isBondingRequiredError(status)) {
                    triggerBondFromAuthError(gatt, status)
                    return
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerBondFromAuthError(gatt: BluetoothGatt, status: Int) {
        appendDiagnostic("Auth probe triggered PIN requirement (GATT $status) — calling createBond()")
        waitingForBondBeforeDiscovery = true
        autoBondTriedThisSession = true
        _state.update {
            it.copy(
                status = BleConnectionStatus.BONDING,
                statusMessage = "Tripper Pod requires PIN pairing — enter 6-digit PIN shown on Pod…"
            )
        }
        val sessionId = activeSessionId
        mainHandler.post { runCatching { gatt.device.createBond() } }
        startBondWatchdog(gatt.device, fallbackGatt = gatt, sessionId = sessionId)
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

    private suspend fun runReDispReadySequence(gatt: BluetoothGatt, includeClose: Boolean = true) {
        if (!isReDispSession || activeGatt !== gatt || !_state.value.isConnected) return
        if (includeClose) {
            writeFrame(TripperReDispProtocol.encodeCloseOrResumeFrame(), "RE_DISP · Close/Resume (0x21 0x00)")
            delay(TripperReDispProtocol.HANDSHAKE_AFTER_CLOSE_DELAY_MS)
            if (activeGatt !== gatt || !_state.value.isConnected) return
        }
        val cal = java.util.Calendar.getInstance()
        writeFrame(
            TripperReDispProtocol.encodeSetTimeFrame(
                hour24 = cal.get(java.util.Calendar.HOUR_OF_DAY),
                minute = cal.get(java.util.Calendar.MINUTE),
                is24h = use24HourClock
            ),
            "RE_DISP · Set Time (0x50)"
        )
        delay(TripperReDispProtocol.HANDSHAKE_AFTER_TIME_DELAY_MS)
        if (activeGatt !== gatt || !_state.value.isConnected) return
        writeFrame(TripperReDispProtocol.encodePingFirmwareFrame(), "RE_DISP · Ping FW #1 (0x03)")
        delay(TripperReDispProtocol.WRITE_DELAY_MS)
        if (activeGatt !== gatt || !_state.value.isConnected) return
        writeFrame(TripperReDispProtocol.encodePingFirmwareFrame(), "RE_DISP · Ping FW #2 (0x03)")
        delay(TripperReDispProtocol.HANDSHAKE_AFTER_PING_DELAY_MS)
        if (activeGatt !== gatt || !_state.value.isConnected) return
        lastReDispTxMs = System.currentTimeMillis()
        _state.update {
            it.copy(statusMessage = "Synced with RE_DISP Tripper Pod")
        }
    }

    private fun startReDispKeepalive(gatt: BluetoothGatt) {
        reDispKeepaliveJob?.cancel()
        reDispKeepaliveJob = scope.launch {
            while (isReDispSession && activeGatt === gatt && _state.value.isConnected) {
                delay(TripperReDispProtocol.KEEPALIVE_INTERVAL_MS)
                if (activeGatt !== gatt || !_state.value.isConnected || !hasBleScanPermissions()) continue
                val char = txCharacteristic ?: continue
                if (isReDispCallAlertActive) {
                    lastReDispTxMs = System.currentTimeMillis()
                    writeChannel.trySend(
                        QueuedGattWrite(gatt, char, TripperReDispProtocol.encodeCallIconKeepaliveFrame())
                    )
                    continue
                }
                val elapsed = System.currentTimeMillis() - lastReDispTxMs
                if (elapsed < TripperReDispProtocol.KEEPALIVE_INTERVAL_MS - 150L) continue
                val frame = lastReDispNavFrame ?: continue
                lastReDispTxMs = System.currentTimeMillis()
                writeChannel.trySend(QueuedGattWrite(gatt, char, frame))
            }
        }
    }

    private fun handleIncomingCharacteristicBytes(uuid: UUID, value: ByteArray) {
        if (TripperReDispProtocol.isReDispCharUuid(uuid)) {
            val parsed = TripperReDispProtocol.parsePodResponse(value)
            if (parsed != null) {
                when (parsed) {
                    is TripperReDispProtocol.PodResponse.Nack -> {
                        appendDiagnostic("RE_DISP NACK (0x02): command rejected [${parsed.rawHex}]", isError = true)
                        _state.update { it.copy(lastPodAckHex = "0x02 NACK (${parsed.rawHex.take(11)})") }
                    }
                    is TripperReDispProtocol.PodResponse.NavAck -> {
                        _state.update { it.copy(lastPodAckHex = "0x10 ACK (${parsed.rawHex.take(11)})") }
                    }
                    is TripperReDispProtocol.PodResponse.FirmwareInfo -> {
                        appendDiagnostic("RE_DISP OS_VERSION (0x03): ${parsed.versionHint} [${parsed.rawHex}]")
                        _state.update {
                            it.copy(
                                podFirmwareRevision = parsed.versionHint,
                                lastPodAckHex = parsed.rawHex
                            )
                        }
                    }
                    is TripperReDispProtocol.PodResponse.Auth -> {
                        if (parsed.accepted) {
                            appendDiagnostic("RE_DISP AUTH accepted (0x20 0x01)")
                            val addr = activeTargetAddress.orEmpty()
                            if (addr.isNotBlank()) {
                                savedAddress = addr
                            }
                            _state.update {
                                it.copy(
                                    awaitingPodPin = false,
                                    lastPodAckHex = "0x20 AUTH OK",
                                    statusMessage = "PIN accepted — syncing Tripper Pod…"
                                )
                            }
                            activeGatt?.let { gatt ->
                                scope.launch { runReDispReadySequence(gatt, includeClose = false) }
                            }
                        } else {
                            appendDiagnostic(
                                "RE_DISP AUTH rejected (0x20 0x${"%02X".format(parsed.statusByte)})",
                                isError = true
                            )
                            _state.update {
                                it.copy(
                                    awaitingPodPin = true,
                                    lastPodAckHex = "0x20 AUTH REJECTED",
                                    statusMessage = "PIN rejected by Tripper Pod — check the 6-digit code and retry"
                                )
                            }
                        }
                    }
                    is TripperReDispProtocol.PodResponse.SessionEvent -> {
                        appendDiagnostic("RE_DISP SESSION (0x21): [${parsed.rawHex}]")
                        _state.update { it.copy(lastPodAckHex = parsed.rawHex) }
                    }
                    is TripperReDispProtocol.PodResponse.SerialInfo -> {
                        appendDiagnostic("RE_DISP SERIAL (0x30): ${parsed.serial} [${parsed.rawHex}]")
                        _state.update { it.copy(lastPodAckHex = "0x30 ${parsed.serial}") }
                    }
                    is TripperReDispProtocol.PodResponse.TimeAck -> {
                        appendDiagnostic("RE_DISP TIME_ACK (0x50): OK [${parsed.rawHex}]")
                        _state.update { it.copy(lastPodAckHex = "0x50 TIME_ACK") }
                    }
                    is TripperReDispProtocol.PodResponse.Unknown -> {
                        appendDiagnostic("RE_DISP RX (0x${"%02X".format(parsed.opcode)}): [${parsed.rawHex}]")
                    }
                }
            }
            return
        }

        when (uuid) {
            TripperProtocolEncoder.FIRMWARE_REVISION_CHAR_UUID -> {
                val fw = BleConnectionSupport.decodeDeviceInfoAscii(value) ?: return
                appendDiagnostic("Pod Firmware Revision (0x2A26): $fw")
                _state.update { it.copy(podFirmwareRevision = fw) }
                return
            }
            TripperProtocolEncoder.MANUFACTURER_NAME_CHAR_UUID -> {
                val mfg = BleConnectionSupport.decodeDeviceInfoAscii(value) ?: return
                appendDiagnostic("Pod Manufacturer (0x2A29): $mfg")
                _state.update { it.copy(podManufacturer = mfg) }
                return
            }
            TripperProtocolEncoder.MODEL_NUMBER_CHAR_UUID -> {
                val model = BleConnectionSupport.decodeDeviceInfoAscii(value) ?: return
                appendDiagnostic("Pod Model (0x2A24): $model")
                _state.update { it.copy(podModelNumber = model) }
                return
            }
        }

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
    private suspend fun enableNotificationsSuspending(gatt: BluetoothGatt, char: BluetoothGattCharacteristic) {
        enableNotificationsSuspendingWithStatus(gatt, char)
    }

    @SuppressLint("MissingPermission")
    private suspend fun enableNotificationsSuspendingWithStatus(gatt: BluetoothGatt, char: BluetoothGattCharacteristic): Int {
        val cccd = char.getDescriptor(TripperProtocolEncoder.CCCD_UUID) ?: return -1
        gattOpMutex.withLock {
            if (activeGatt !== gatt || !hasBleScanPermissions()) return -1
            val deferred = CompletableDeferred<Int>()
            pendingDescriptorOp = deferred
            try {
                val started = withContext(Dispatchers.Main.immediate) {
                    gatt.setCharacteristicNotification(char, true)
                    val value = if ((char.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0 &&
                        (char.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0
                    ) {
                        BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                    } else {
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = value
                        @Suppress("DEPRECATION")
                        gatt.writeDescriptor(cccd)
                    }
                }
                return if (started) {
                    withTimeoutOrNull(GATT_OP_TIMEOUT_MS) { deferred.await() } ?: 8
                } else {
                    133
                }
            } catch (_: Exception) {
                return 133
            } finally {
                if (pendingDescriptorOp === deferred) pendingDescriptorOp = null
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun readCharacteristicSuspending(gatt: BluetoothGatt, char: BluetoothGattCharacteristic) {
        readCharacteristicSuspendingWithStatus(gatt, char)
    }

    @SuppressLint("MissingPermission")
    private suspend fun readCharacteristicSuspendingWithStatus(gatt: BluetoothGatt, char: BluetoothGattCharacteristic): Int {
        gattOpMutex.withLock {
            if (activeGatt !== gatt || !hasBleScanPermissions()) return -1
            val deferred = CompletableDeferred<Int>()
            pendingReadOp = deferred
            try {
                val started = withContext(Dispatchers.Main.immediate) {
                    gatt.readCharacteristic(char)
                }
                return if (started) {
                    withTimeoutOrNull(GATT_OP_TIMEOUT_MS) { deferred.await() } ?: 8
                } else {
                    133
                }
            } catch (_: Exception) {
                return 133
            } finally {
                if (pendingReadOp === deferred) pendingReadOp = null
            }
        }
    }

    private fun resolveTelemetryNotifyCharacteristic(gatt: BluetoothGatt): BluetoothGattCharacteristic? {
        // Priority 1: Re-engineered Royal Enfield RE_DISP bidirectional characteristic (01FF0101-…)
        gatt.services.orEmpty()
            .firstOrNull { TripperReDispProtocol.isReDispServiceUuid(it.uuid) }
            ?.characteristics.orEmpty()
            .firstOrNull { TripperReDispProtocol.isReDispCharUuid(it.uuid) }
            ?.let { return it }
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
        // Priority 1: Re-engineered Royal Enfield RE_DISP Tripper Pod (01FF0100-… / 01FF0101-…)
        gatt.services.orEmpty()
            .firstOrNull { TripperReDispProtocol.isReDispServiceUuid(it.uuid) }
            ?.characteristics.orEmpty()
            .firstOrNull { TripperReDispProtocol.isReDispCharUuid(it.uuid) }
            ?.let { return it }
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
            while (_state.value.isConnected && activeGatt === gatt) {
                try {
                    if (hasBleScanPermissions()) {
                        withContext(Dispatchers.Main.immediate) {
                            runCatching { gatt.readRemoteRssi() }
                        }
                    }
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
        bondWatchdogJob?.cancel()
        postConnectSetupJob?.cancel()
        reDispKeepaliveJob?.cancel()
        rfcommMonitorJob?.cancel()
        writePumpJob?.cancel()
        writeChannel.close()
        runCatching { activeRfcommSocket?.close() }
        activeRfcommSocket = null
        activeRfcommOut = null
        try {
            appContext.unregisterReceiver(btStateReceiver)
        } catch (_: Exception) {
        }
        gattServerManager.stop()
        if (hasBleScanPermissions()) {
            mainHandler.post {
                runCatching { bluetoothAdapter?.bluetoothLeScanner?.stopScan(leScanCallback) }
                val gatt = synchronized(gattLock) {
                    activeSessionId = connectSessionGen.incrementAndGet()
                    val prev = activeGatt
                    activeGatt = null
                    prev
                }
                gatt?.let {
                    runCatching { it.disconnect() }
                    runCatching { it.close() }
                }
            }
        }
    }
}
