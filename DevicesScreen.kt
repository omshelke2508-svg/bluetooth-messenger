package com.bluechat.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bluechat.app.data.ConnectionState
import com.bluechat.app.data.ConversationSummary
import com.bluechat.app.data.PeerDevice
import com.bluechat.app.ui.BlueChatUiState
import com.bluechat.app.ui.components.AvatarBadge
import com.bluechat.app.ui.components.formatConversationTime
import com.bluechat.app.ui.components.signalLabel
import com.bluechat.app.ui.theme.ConnectedGreen
import com.bluechat.app.ui.theme.ConnectedGreenDark

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    uiState: BlueChatUiState,
    snackbarHostState: SnackbarHostState,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onToggleScan: () -> Unit,
    onDeviceClick: (PeerDevice) -> Unit,
    onConversationClick: (String) -> Unit,
    onStartListening: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "BlueChat",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = uiState.settings.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onMakeDiscoverable,
                        enabled = uiState.hasPermissions && uiState.isBluetoothEnabled
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = "Make device discoverable",
                            tint = if (uiState.isDiscoverable) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ConnectionStatusCard(
                    connectionState = uiState.connectionState,
                    isDiscoverable = uiState.isDiscoverable,
                    onRequestPermissions = onRequestPermissions,
                    onEnableBluetooth = onEnableBluetooth,
                    onOpenConnectedChat = { addr -> onConversationClick(addr) },
                    onStartListening = onStartListening,
                    onDisconnect = onDisconnect,
                    onRetryConnect = { device -> onDeviceClick(device) }
                )
            }

            if (uiState.hasPermissions && uiState.isBluetoothEnabled) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onToggleScan,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (uiState.isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Stop Scan")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Radar,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Scan Nearby")
                            }
                        }

                        FilledTonalButton(
                            onClick = onMakeDiscoverable,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (uiState.isDiscoverable) "Visible" else "Discoverable")
                        }
                    }
                }
            }

            if (uiState.conversations.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Recent Chats",
                        subtitle = "${uiState.conversations.size}"
                    )
                }
                items(
                    items = uiState.conversations,
                    key = { "chat_${it.peerAddress}" }
                ) { summary ->
                    val isPeerConnected = uiState.connectionState is ConnectionState.Connected &&
                        uiState.connectionState.device.address == summary.peerAddress
                    ConversationRow(
                        summary = summary,
                        isOnline = isPeerConnected,
                        onClick = { onConversationClick(summary.peerAddress) }
                    )
                }
            }

            if (uiState.hasPermissions && uiState.isBluetoothEnabled) {
                item {
                    SectionHeader(
                        title = "Paired Devices",
                        subtitle = if (uiState.pairedDevices.isEmpty()) "None" else "${uiState.pairedDevices.size}"
                    )
                }

                if (uiState.pairedDevices.isEmpty()) {
                    item {
                        EmptyHintCard(
                            text = "No paired devices yet. Scan for nearby phones or pair in Android Bluetooth settings."
                        )
                    }
                } else {
                    items(
                        items = uiState.pairedDevices,
                        key = { "paired_${it.address}" }
                    ) { device ->
                        val isConnected = uiState.connectionState is ConnectionState.Connected &&
                            uiState.connectionState.device.address == device.address
                        val isConnecting = uiState.connectionState is ConnectionState.Connecting &&
                            uiState.connectionState.device.address == device.address
                        DeviceRow(
                            device = device,
                            isConnected = isConnected,
                            isConnecting = isConnecting,
                            onClick = { onDeviceClick(device) }
                        )
                    }
                }

                item {
                    SectionHeader(
                        title = "Nearby Devices",
                        subtitle = when {
                            uiState.isScanning -> "Scanning..."
                            uiState.discoveredDevices.isEmpty() -> "Tap Scan"
                            else -> "${uiState.discoveredDevices.size}"
                        }
                    )
                }

                if (uiState.discoveredDevices.isEmpty()) {
                    item {
                        EmptyHintCard(
                            text = if (uiState.isScanning) {
                                "Looking for nearby Bluetooth devices with Discoverable enabled..."
                            } else {
                                "Open BlueChat on the other Android phone, tap Discoverable, then tap Scan Nearby."
                            }
                        )
                    }
                } else {
                    items(
                        items = uiState.discoveredDevices,
                        key = { "found_${it.address}" }
                    ) { device ->
                        val isConnected = uiState.connectionState is ConnectionState.Connected &&
                            uiState.connectionState.device.address == device.address
                        val isConnecting = uiState.connectionState is ConnectionState.Connecting &&
                            uiState.connectionState.device.address == device.address
                        DeviceRow(
                            device = device,
                            isConnected = isConnected,
                            isConnecting = isConnecting,
                            onClick = { onDeviceClick(device) }
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ConnectionStatusCard(
    connectionState: ConnectionState,
    isDiscoverable: Boolean,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenConnectedChat: (String) -> Unit,
    onStartListening: () -> Unit,
    onDisconnect: () -> Unit,
    onRetryConnect: (PeerDevice) -> Unit
) {
    val onlineColor = if (isSystemInDarkTheme()) ConnectedGreenDark else ConnectedGreen
    val containerColor = when (connectionState) {
        is ConnectionState.Connected -> MaterialTheme.colorScheme.primaryContainer
        is ConnectionState.Error -> MaterialTheme.colorScheme.errorContainer
        is ConnectionState.PermissionRequired,
        is ConnectionState.BluetoothDisabled,
        is ConnectionState.BluetoothUnavailable -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surface
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val icon = when (connectionState) {
                    is ConnectionState.Connected -> Icons.Rounded.BluetoothConnected
                    is ConnectionState.Listening,
                    is ConnectionState.Connecting -> Icons.Rounded.BluetoothSearching
                    is ConnectionState.BluetoothDisabled,
                    is ConnectionState.BluetoothUnavailable -> Icons.Rounded.BluetoothDisabled
                    is ConnectionState.Error -> Icons.Rounded.ErrorOutline
                    else -> Icons.Rounded.Bluetooth
                }
                val iconTint = when (connectionState) {
                    is ConnectionState.Connected -> onlineColor
                    is ConnectionState.Error -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    val title = when (connectionState) {
                        ConnectionState.BluetoothUnavailable -> "Bluetooth unavailable"
                        ConnectionState.PermissionRequired -> "Permissions required"
                        ConnectionState.BluetoothDisabled -> "Bluetooth is turned off"
                        ConnectionState.Idle -> "Ready to connect"
                        ConnectionState.Listening -> "Listening for incoming chats"
                        is ConnectionState.Connecting -> "Connecting to ${connectionState.device.name}..."
                        is ConnectionState.Connected -> "Connected to ${connectionState.peerDisplayName}"
                        is ConnectionState.Error -> "Connection failed"
                    }
                    val subtitle = when (connectionState) {
                        ConnectionState.BluetoothUnavailable -> "This device does not support Bluetooth messaging."
                        ConnectionState.PermissionRequired -> "Allow nearby Bluetooth access to discover and message phones."
                        ConnectionState.BluetoothDisabled -> "Turn on Bluetooth to send and receive offline messages."
                        ConnectionState.Idle -> "Tap a device below or start listening for connections."
                        ConnectionState.Listening -> if (isDiscoverable) {
                            "Visible to nearby phones. Open BlueChat on another device to connect."
                        } else {
                            "Waiting for a peer to connect. Tap Discoverable if they cannot see you."
                        }
                        is ConnectionState.Connecting -> connectionState.device.address
                        is ConnectionState.Connected -> "Direct offline Bluetooth (RFCOMM) link active"
                        is ConnectionState.Error -> connectionState.message
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (connectionState is ConnectionState.Connecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                }
            }

            when (connectionState) {
                ConnectionState.PermissionRequired -> {
                    Button(
                        onClick = onRequestPermissions,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Grant Bluetooth Permissions")
                    }
                }

                ConnectionState.BluetoothDisabled -> {
                    Button(
                        onClick = onEnableBluetooth,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Turn On Bluetooth")
                    }
                }

                ConnectionState.Idle -> {
                    Button(
                        onClick = onStartListening,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Start Listening")
                    }
                }

                is ConnectionState.Connected -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onOpenConnectedChat(connectionState.device.address) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChatBubbleOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Open Chat")
                        }
                        TextButton(onClick = onDisconnect) {
                            Text("Disconnect")
                        }
                    }
                }

                is ConnectionState.Error -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        connectionState.lastDevice?.let { device ->
                            Button(onClick = { onRetryConnect(device) }) {
                                Text("Retry")
                            }
                        } ?: TextButton(onClick = onStartListening) {
                            Text("Listen again")
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 4.dp, end = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ConversationRow(
    summary: ConversationSummary,
    isOnline: Boolean,
    onClick: () -> Unit
) {
    val onlineColor = if (isSystemInDarkTheme()) ConnectedGreenDark else ConnectedGreen
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                AvatarBadge(name = summary.peerName)
                if (isOnline) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(onlineColor)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = summary.peerName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatConversationTime(summary.lastTimestamp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = summary.lastMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (summary.unreadCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = summary.unreadCount.coerceAtMost(99).toString(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(
    device: PeerDevice,
    isConnected: Boolean,
    isConnecting: Boolean,
    onClick: () -> Unit
) {
    val onlineColor = if (isSystemInDarkTheme()) ConnectedGreenDark else ConnectedGreen
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !isConnecting, onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarBadge(
                name = device.name,
                containerColor = if (isConnected) {
                    onlineColor.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = if (isConnected) {
                    onlineColor
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    add(device.address)
                    signalLabel(device.rssi)?.let { add(it) }
                    if (device.isPaired) add("Paired")
                }.joinToString(" • ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                isConnecting -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                isConnected -> Text(
                    text = "Open",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = onlineColor
                )
                else -> Icon(
                    imageVector = Icons.Rounded.Bluetooth,
                    contentDescription = "Connect",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun EmptyHintCard(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(14.dp)
        )
    }
}
