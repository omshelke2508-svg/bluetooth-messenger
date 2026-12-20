package com.bluechat.app.data

import androidx.compose.runtime.Immutable

@Immutable
data class PeerDevice(
    val name: String,
    val address: String,
    val isPaired: Boolean,
    val rssi: Short? = null
)

enum class MessageStatus {
    SENDING,
    SENT,
    DELIVERED,
    FAILED
}

@Immutable
data class ChatMessage(
    val id: String,
    val peerAddress: String,
    val senderName: String,
    val text: String,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val status: MessageStatus = if (isOutgoing) MessageStatus.SENDING else MessageStatus.DELIVERED
)

@Immutable
data class ConversationSummary(
    val peerAddress: String,
    val peerName: String,
    val lastMessage: String,
    val lastTimestamp: Long,
    val unreadCount: Int
)

sealed interface ConnectionState {
    data object BluetoothUnavailable : ConnectionState
    data object PermissionRequired : ConnectionState
    data object BluetoothDisabled : ConnectionState
    data object Idle : ConnectionState
    data object Listening : ConnectionState
    data class Connecting(val device: PeerDevice) : ConnectionState
    data class Connected(val device: PeerDevice, val peerDisplayName: String) : ConnectionState
    data class Error(val message: String, val lastDevice: PeerDevice? = null) : ConnectionState
}

@Immutable
data class BlueChatSettings(
    val displayName: String,
    val autoListen: Boolean = true
)
