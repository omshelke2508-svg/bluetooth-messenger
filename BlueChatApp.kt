package com.bluechat.app.ui

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bluechat.app.bluetooth.BluetoothConstants
import com.bluechat.app.bluetooth.BluetoothPermissionHelper
import com.bluechat.app.ui.components.SettingsDialog
import com.bluechat.app.ui.screens.ChatScreen
import com.bluechat.app.ui.screens.DevicesScreen

@Composable
fun BlueChatApp(
    viewModel: ChatViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionsAndBluetooth()
    }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPermissionsAndBluetooth()
    }

    val discoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_CANCELED) {
            viewModel.notifyDiscoverableEnabled()
        }
    }

    // Re-check Bluetooth and permission state whenever returning from system settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndBluetooth()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Collect transient status messages for snackbar display.
    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val requestPermissions = {
        permissionLauncher.launch(BluetoothPermissionHelper.requiredPermissions())
    }

    val requestEnableBluetooth = {
        enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }

    val requestDiscoverable = {
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(
                BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,
                BluetoothConstants.DISCOVERABLE_DURATION_SECONDS
            )
        }
        discoverableLauncher.launch(intent)
    }

    when (val screen = uiState.screen) {
        AppScreen.Devices -> {
            DevicesScreen(
                uiState = uiState,
                snackbarHostState = snackbarHostState,
                onRequestPermissions = requestPermissions,
                onEnableBluetooth = requestEnableBluetooth,
                onMakeDiscoverable = requestDiscoverable,
                onToggleScan = viewModel::toggleScan,
                onDeviceClick = viewModel::connectToDevice,
                onConversationClick = viewModel::openChat,
                onStartListening = viewModel::startListening,
                onDisconnect = viewModel::disconnect,
                onOpenSettings = viewModel::openSettings
            )
        }

        is AppScreen.Chat -> {
            BackHandler { viewModel.navigateBackToDevices() }
            ChatScreen(
                uiState = uiState,
                peerAddress = screen.peerAddress,
                snackbarHostState = snackbarHostState,
                onBack = viewModel::navigateBackToDevices,
                onSendMessage = viewModel::sendMessage,
                onComposerChanged = viewModel::onComposerTextChanged,
                onReconnect = { viewModel.reconnectToPeer(screen.peerAddress) },
                onDisconnect = viewModel::disconnect,
                onClearChat = { viewModel.clearChat(screen.peerAddress) }
            )
        }
    }

    if (uiState.showSettingsDialog) {
        SettingsDialog(
            settings = uiState.settings,
            hasHistory = uiState.conversations.isNotEmpty(),
            onDismiss = viewModel::dismissSettings,
            onSave = viewModel::saveSettings,
            onClearAllHistory = viewModel::clearAllHistory
        )
    }
}
