package com.bluechat.app.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.bluechat.app.data.PeerDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class BluetoothDeviceDiscovery(private val context: Context) {

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _isBluetoothEnabled = MutableStateFlow(adapter?.isEnabled == true)
    val isBluetoothEnabled: StateFlow<Boolean> = _isBluetoothEnabled.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isDiscoverable = MutableStateFlow(false)
    val isDiscoverable: StateFlow<Boolean> = _isDiscoverable.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<PeerDevice>>(emptyList())
    val pairedDevices: StateFlow<List<PeerDevice>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<PeerDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<PeerDevice>> = _discoveredDevices.asStateFlow()

    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(
                        BluetoothAdapter.EXTRA_STATE,
                        BluetoothAdapter.ERROR
                    )
                    val enabled = state == BluetoothAdapter.STATE_ON
                    _isBluetoothEnabled.value = enabled
                    if (!enabled) {
                        _isScanning.value = false
                        _isDiscoverable.value = false
                        _discoveredDevices.value = emptyList()
                    } else {
                        refreshPairedDevices()
                    }
                }

                BluetoothAdapter.ACTION_SCAN_MODE_CHANGED -> {
                    val mode = intent.getIntExtra(
                        BluetoothAdapter.EXTRA_SCAN_MODE,
                        BluetoothAdapter.SCAN_MODE_NONE
                    )
                    _isDiscoverable.value =
                        mode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
                }

                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _isScanning.value = true
                }

                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                }

                BluetoothDevice.ACTION_FOUND -> {
                    val device = IntentCompat.getParcelableExtra(
                        intent,
                        BluetoothDevice.EXTRA_DEVICE,
                        BluetoothDevice::class.java
                    ) ?: return
                    val rssiValue = intent.getShortExtra(
                        BluetoothDevice.EXTRA_RSSI,
                        Short.MIN_VALUE
                    ).takeIf { it != Short.MIN_VALUE }
                    val peer = device.toPeerDevice(context, rssi = rssiValue) ?: return

                    // Keep newly discovered devices separate from already-paired devices.
                    val alreadyPaired = _pairedDevices.value.any { it.address == peer.address }
                    if (!alreadyPaired) {
                        _discoveredDevices.update { current ->
                            val existingIndex = current.indexOfFirst { it.address == peer.address }
                            if (existingIndex >= 0) {
                                current.toMutableList().apply { set(existingIndex, peer) }
                            } else {
                                current + peer
                            }
                        }
                    }
                }

                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    refreshPairedDevices()
                }
            }
        }
    }

    fun startObserving() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_SCAN_MODE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        receiverRegistered = true
        refreshState()
    }

    fun stopObserving() {
        stopScan()
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(receiver) }
        receiverRegistered = false
    }

    fun refreshState() {
        _isBluetoothEnabled.value = adapter?.isEnabled == true
        refreshDiscoverableState()
        refreshPairedDevices()
    }

    fun refreshDiscoverableState() {
        if (!BluetoothPermissionHelper.hasScanPermission(context)) {
            _isDiscoverable.value = false
            return
        }
        _isDiscoverable.value = try {
            adapter?.scanMode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
        } catch (_: SecurityException) {
            false
        }
    }

    fun refreshPairedDevices() {
        val btAdapter = adapter ?: return
        if (!BluetoothPermissionHelper.hasConnectPermission(context) || !btAdapter.isEnabled) {
            _pairedDevices.value = emptyList()
            return
        }
        val paired = try {
            btAdapter.bondedDevices
                .orEmpty()
                .mapNotNull { it.toPeerDevice(context) }
                .sortedBy { it.name.lowercase() }
        } catch (_: SecurityException) {
            emptyList()
        }
        _pairedDevices.value = paired
    }

    fun startScan(): Boolean {
        val btAdapter = adapter ?: return false
        if (!btAdapter.isEnabled || !BluetoothPermissionHelper.hasScanPermission(context)) {
            return false
        }
        return try {
            if (btAdapter.isDiscovering) {
                btAdapter.cancelDiscovery()
            }
            _discoveredDevices.value = emptyList()
            val started = btAdapter.startDiscovery()
            _isScanning.value = started
            started
        } catch (_: SecurityException) {
            _isScanning.value = false
            false
        }
    }

    fun stopScan() {
        val btAdapter = adapter ?: return
        if (!BluetoothPermissionHelper.hasScanPermission(context)) return
        try {
            if (btAdapter.isDiscovering) {
                btAdapter.cancelDiscovery()
            }
        } catch (_: SecurityException) {
            // Permission revoked while scanning.
        } finally {
            _isScanning.value = false
        }
    }

    fun getRemoteDevice(address: String): BluetoothDevice? {
        val btAdapter = adapter ?: return null
        return try {
            btAdapter.getRemoteDevice(address)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun BluetoothDevice.toPeerDevice(
        context: Context,
        rssi: Short? = null
    ): PeerDevice? {
        if (!BluetoothPermissionHelper.hasConnectPermission(context)) return null
        return try {
            val safeName = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Bluetooth Device"
            val bonded = bondState == BluetoothDevice.BOND_BONDED
            PeerDevice(
                name = safeName,
                address = address,
                isPaired = bonded,
                rssi = rssi
            )
        } catch (_: SecurityException) {
            null
        }
    }
}
