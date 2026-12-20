package com.bluechat.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bluechat.app.bluetooth.BluetoothChatService
import com.bluechat.app.bluetooth.BluetoothDeviceDiscovery
import com.bluechat.app.bluetooth.BluetoothPermissionHelper
import com.bluechat.app.bluetooth.TransportEvent
import com.bluechat.app.data.BlueChatSettings
import com.bluechat.app.data.ChatMessage
import com.bluechat.app.data.ChatStore
import com.bluechat.app.data.ConnectionState
import com.bluechat.app.data.ConversationSummary
import com.bluechat.app.data.MessageStatus
import com.bluechat.app.data.PeerDevice
import com.bluechat.app.data.WirePacket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface AppScreen {
    data object Devices : AppScreen
    data class Chat(val peerAddress: String) : AppScreen
}

data class BlueChatUiState(
    val screen: AppScreen = AppScreen.Devices,
    val settings: BlueChatSettings = BlueChatSettings(displayName = "Android Device"),
    val hasPermissions: Boolean = false,
    val isBluetoothAvailable: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val isScanning: Boolean = false,
    val isDiscoverable: Boolean = false,
    val connectionState: ConnectionState = ConnectionState.Idle,
    val pairedDevices: List<PeerDevice> = emptyList(),
    val discoveredDevices: List<PeerDevice> = emptyList(),
    val conversations: List<ConversationSummary> = emptyList(),
    val activeMessages: List<ChatMessage> = emptyList(),
    val activePeerName: String = "",
    val activePeerAddress: String? = null,
    val isPeerTyping: Boolean = false,
    val showSettingsDialog: Boolean = false
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val store = ChatStore(appContext)
    private val discovery = BluetoothDeviceDiscovery(appContext)

    private var settings: BlueChatSettings = store.loadSettings()
    private val threads = mutableMapOf<String, List<ChatMessage>>()
    private val peerNames = mutableMapOf<String, String>()
    private val unreadCounts = mutableMapOf<String, Int>()
    private val typingByPeer = mutableMapOf<String, Boolean>()

    private val chatService = BluetoothChatService(
        context = appContext,
        adapterProvider = { discovery.adapter },
        localDisplayNameProvider = { settings.displayName },
        autoListenProvider = { settings.autoListen }
    )

    private val _uiState = MutableStateFlow(
        BlueChatUiState(
            settings = settings,
            isBluetoothAvailable = discovery.adapter != null
        )
    )
    val uiState: StateFlow<BlueChatUiState> = _uiState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private var typingStopJob: Job? = null
    private var lastSentTyping = false

    init {
        val stored = store.loadHistory()
        threads.putAll(stored.threads)
        peerNames.putAll(stored.peerNames)

        discovery.startObserving()
        refreshPermissionsAndBluetooth()

        observeDiscovery()
        observeConnectionState()
        observeTransportEvents()
        publishState()
    }

    private fun observeDiscovery() {
        viewModelScope.launch {
            discovery.isBluetoothEnabled.collect { enabled ->
                updateEnvironment(enabled)
            }
        }
        viewModelScope.launch {
            discovery.isScanning.collect { scanning ->
                _uiState.update { it.copy(isScanning = scanning) }
            }
        }
        viewModelScope.launch {
            discovery.isDiscoverable.collect { discoverable ->
                _uiState.update { it.copy(isDiscoverable = discoverable) }
            }
        }
        viewModelScope.launch {
            discovery.pairedDevices.collect { paired ->
                _uiState.update { it.copy(pairedDevices = paired) }
            }
        }
        viewModelScope.launch {
            discovery.discoveredDevices.collect { found ->
                _uiState.update { it.copy(discoveredDevices = found) }
            }
        }
    }

    private fun observeConnectionState() {
        viewModelScope.launch {
            chatService.connectionState.collect { connState ->
                if (connState is ConnectionState.Connected) {
                    peerNames[connState.device.address] = connState.peerDisplayName
                    persistHistory()
                    // Automatically open the chat screen when a peer connects or accepts.
                    val currentScreen = _uiState.value.screen
                    if (currentScreen is AppScreen.Devices) {
                        unreadCounts[connState.device.address] = 0
                        _uiState.update {
                            it.copy(
                                screen = AppScreen.Chat(connState.device.address),
                                connectionState = connState
                            )
                        }
                    } else {
                        _uiState.update { it.copy(connectionState = connState) }
                    }
                    publishState()
                } else {
                    _uiState.update { it.copy(connectionState = connState) }
                    publishState()
                }
            }
        }
    }

    private fun observeTransportEvents() {
        viewModelScope.launch {
            chatService.events.collect { event ->
                when (event) {
                    is TransportEvent.PeerHello -> {
                        peerNames[event.peerAddress] = event.displayName
                        persistHistory()
                        publishState()
                    }

                    is TransportEvent.MessageReceived -> {
                        typingByPeer[event.peerAddress] = false
                        val message = ChatMessage(
                            id = event.packet.id,
                            peerAddress = event.peerAddress,
                            senderName = event.packet.senderName,
                            text = event.packet.text,
                            timestamp = event.packet.timestamp,
                            isOutgoing = false,
                            status = MessageStatus.DELIVERED
                        )
                        val existing = threads[event.peerAddress].orEmpty()
                        if (existing.none { it.id == message.id }) {
                            threads[event.peerAddress] = existing + message
                            peerNames[event.peerAddress] = event.packet.senderName
                            val viewingThisChat = (_uiState.value.screen as? AppScreen.Chat)
                                ?.peerAddress == event.peerAddress
                            if (!viewingThisChat) {
                                unreadCounts[event.peerAddress] =
                                    (unreadCounts[event.peerAddress] ?: 0) + 1
                                _snackbarMessages.tryEmit(
                                    "${event.packet.senderName}: ${event.packet.text.take(40)}"
                                )
                            }
                            persistHistory()
                            publishState()
                        }
                    }

                    is TransportEvent.AckReceived -> {
                        updateMessageStatus(
                            peerAddress = event.peerAddress,
                            messageId = event.messageId,
                            newStatus = MessageStatus.DELIVERED
                        )
                    }

                    is TransportEvent.OutgoingWriteSucceeded -> {
                        updateMessageStatusById(
                            messageId = event.messageId,
                            newStatus = MessageStatus.SENT,
                            onlyIf = MessageStatus.SENDING
                        )
                    }

                    is TransportEvent.OutgoingWriteFailed -> {
                        updateMessageStatusById(
                            messageId = event.messageId,
                            newStatus = MessageStatus.FAILED
                        )
                    }

                    is TransportEvent.TypingChanged -> {
                        typingByPeer[event.peerAddress] = event.isTyping
                        publishState()
                    }

                    is TransportEvent.PeerDisconnected -> {
                        typingByPeer[event.peerAddress] = false
                        lastSentTyping = false
                        typingStopJob?.cancel()
                        val peerLabel = peerNames[event.peerAddress] ?: "Peer"
                        _snackbarMessages.tryEmit(
                            if (event.byPeer) "$peerLabel disconnected" else "Disconnected from $peerLabel"
                        )
                        publishState()
                    }
                }
            }
        }
    }

    fun refreshPermissionsAndBluetooth() {
        val hasPermissions = BluetoothPermissionHelper.hasAllPermissions(appContext)
        val hasAdapter = discovery.adapter != null
        discovery.refreshState()
        val enabled = discovery.isBluetoothEnabled.value
        _uiState.update {
            it.copy(
                hasPermissions = hasPermissions,
                isBluetoothAvailable = hasAdapter,
                isBluetoothEnabled = enabled
            )
        }
        chatService.updateEnvironmentState(
            hasAdapter = hasAdapter,
            hasPermissions = hasPermissions,
            isBluetoothEnabled = enabled
        )
    }

    private fun updateEnvironment(enabled: Boolean) {
        val hasPermissions = BluetoothPermissionHelper.hasAllPermissions(appContext)
        val hasAdapter = discovery.adapter != null
        _uiState.update {
            it.copy(
                hasPermissions = hasPermissions,
                isBluetoothAvailable = hasAdapter,
                isBluetoothEnabled = enabled
            )
        }
        chatService.updateEnvironmentState(
            hasAdapter = hasAdapter,
            hasPermissions = hasPermissions,
            isBluetoothEnabled = enabled
        )
    }

    fun toggleScan() {
        if (!_uiState.value.hasPermissions || !_uiState.value.isBluetoothEnabled) return
        if (_uiState.value.isScanning) {
            discovery.stopScan()
        } else {
            val started = discovery.startScan()
            if (!started) {
                _snackbarMessages.tryEmit("Unable to start scanning for Bluetooth devices")
            }
        }
    }

    fun connectToDevice(device: PeerDevice) {
        if (!_uiState.value.hasPermissions) {
            _snackbarMessages.tryEmit("Bluetooth permissions are required first")
            return
        }
        if (!_uiState.value.isBluetoothEnabled) {
            _snackbarMessages.tryEmit("Turn on Bluetooth to connect")
            return
        }
        val current = _uiState.value.connectionState
        if (current is ConnectionState.Connected && current.device.address == device.address) {
            openChat(device.address)
            return
        }
        discovery.stopScan()
        val remote = discovery.getRemoteDevice(device.address)
        if (remote == null) {
            _snackbarMessages.tryEmit("Invalid Bluetooth device address")
            return
        }
        peerNames[device.address] = peerNames[device.address] ?: device.name
        chatService.connect(remote, device)
    }

    fun reconnectToPeer(peerAddress: String) {
        val knownDevice = _uiState.value.pairedDevices.firstOrNull { it.address == peerAddress }
            ?: _uiState.value.discoveredDevices.firstOrNull { it.address == peerAddress }
            ?: PeerDevice(
                name = peerNames[peerAddress] ?: peerAddress,
                address = peerAddress,
                isPaired = false
            )
        connectToDevice(knownDevice)
    }

    fun openChat(peerAddress: String) {
        unreadCounts[peerAddress] = 0
        _uiState.update { it.copy(screen = AppScreen.Chat(peerAddress)) }
        publishState()
    }

    fun navigateBackToDevices() {
        setTyping(false)
        _uiState.update { it.copy(screen = AppScreen.Devices) }
        publishState()
    }

    fun disconnect() {
        setTyping(false)
        chatService.disconnect(resumeListening = settings.autoListen)
    }

    fun startListening() {
        chatService.startListening()
    }

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        val connected = _uiState.value.connectionState as? ConnectionState.Connected
        if (connected == null) {
            _snackbarMessages.tryEmit("Connect to a device to send messages")
            return
        }

        setTyping(false)

        val peerAddress = connected.device.address
        val packet = WirePacket.TextMessage(
            id = UUID.randomUUID().toString(),
            senderName = settings.displayName,
            text = text,
            timestamp = System.currentTimeMillis()
        )
        val outgoing = ChatMessage(
            id = packet.id,
            peerAddress = peerAddress,
            senderName = settings.displayName,
            text = packet.text,
            timestamp = packet.timestamp,
            isOutgoing = true,
            status = MessageStatus.SENDING
        )

        threads[peerAddress] = threads[peerAddress].orEmpty() + outgoing
        peerNames[peerAddress] = connected.peerDisplayName
        val queued = chatService.sendMessage(packet)
        if (!queued) {
            updateMessageStatus(peerAddress, packet.id, MessageStatus.FAILED)
        } else {
            persistHistory()
            publishState()
        }
    }

    fun onComposerTextChanged(text: String) {
        val connected = _uiState.value.connectionState is ConnectionState.Connected
        if (!connected) return

        if (text.isNotEmpty()) {
            setTyping(true)
            typingStopJob?.cancel()
            typingStopJob = viewModelScope.launch {
                delay(2000L)
                setTyping(false)
            }
        } else {
            typingStopJob?.cancel()
            setTyping(false)
        }
    }

    private fun setTyping(isTyping: Boolean) {
        if (lastSentTyping == isTyping) return
        lastSentTyping = isTyping
        chatService.sendTyping(isTyping)
    }

    fun clearChat(peerAddress: String) {
        threads.remove(peerAddress)
        unreadCounts.remove(peerAddress)
        persistHistory()
        publishState()
        _snackbarMessages.tryEmit("Conversation cleared")
    }

    fun openSettings() {
        _uiState.update { it.copy(showSettingsDialog = true) }
    }

    fun dismissSettings() {
        _uiState.update { it.copy(showSettingsDialog = false) }
    }

    fun saveSettings(displayName: String, autoListen: Boolean) {
        val cleanName = displayName.trim().ifEmpty { settings.displayName }.take(40)
        settings = BlueChatSettings(displayName = cleanName, autoListen = autoListen)
        store.saveSettings(settings)
        _uiState.update { it.copy(settings = settings, showSettingsDialog = false) }

        if (_uiState.value.connectionState is ConnectionState.Connected) {
            chatService.sendHelloUpdate(cleanName)
        } else if (autoListen && _uiState.value.hasPermissions && _uiState.value.isBluetoothEnabled) {
            chatService.startListening()
        }
        _snackbarMessages.tryEmit("Settings saved")
    }

    fun clearAllHistory() {
        threads.clear()
        peerNames.clear()
        unreadCounts.clear()
        store.clearAllHistory()
        _uiState.update { it.copy(showSettingsDialog = false) }
        publishState()
        _snackbarMessages.tryEmit("All chat history deleted")
    }

    fun notifyDiscoverableEnabled() {
        discovery.refreshDiscoverableState()
        _snackbarMessages.tryEmit("Device is now discoverable for nearby phones")
    }

    private fun updateMessageStatus(
        peerAddress: String,
        messageId: String,
        newStatus: MessageStatus,
        onlyIf: MessageStatus? = null
    ) {
        val list = threads[peerAddress] ?: return
        var changed = false
        val updated = list.map { msg ->
            if (msg.id == messageId && (onlyIf == null || msg.status == onlyIf)) {
                changed = true
                msg.copy(status = newStatus)
            } else {
                msg
            }
        }
        if (changed) {
            threads[peerAddress] = updated
            persistHistory()
            publishState()
        }
    }

    private fun updateMessageStatusById(
        messageId: String,
        newStatus: MessageStatus,
        onlyIf: MessageStatus? = null
    ) {
        val targetPeer = threads.entries.firstOrNull { (_, messages) ->
            messages.any { it.id == messageId }
        }?.key ?: return
        updateMessageStatus(targetPeer, messageId, newStatus, onlyIf)
    }

    private fun persistHistory() {
        val snapshotThreads = threads.toMap()
        val snapshotNames = peerNames.toMap()
        viewModelScope.launch(Dispatchers.IO) {
            store.saveHistory(snapshotThreads, snapshotNames)
        }
    }

    private fun publishState() {
        val currentScreen = _uiState.value.screen
        val activeAddress = (currentScreen as? AppScreen.Chat)?.peerAddress
        val conn = _uiState.value.connectionState

        val activeMessages = activeAddress?.let { threads[it].orEmpty() }.orEmpty()
        val activePeerName = activeAddress?.let { addr ->
            if (conn is ConnectionState.Connected && conn.device.address == addr) {
                conn.peerDisplayName
            } else {
                peerNames[addr] ?: addr
            }
        }.orEmpty()

        val summaries = threads.entries
            .mapNotNull { (address, messages) ->
                val last = messages.lastOrNull() ?: return@mapNotNull null
                ConversationSummary(
                    peerAddress = address,
                    peerName = peerNames[address] ?: last.senderName.ifEmpty { address },
                    lastMessage = if (last.isOutgoing) "You: ${last.text}" else last.text,
                    lastTimestamp = last.timestamp,
                    unreadCount = unreadCounts[address] ?: 0
                )
            }
            .sortedByDescending { it.lastTimestamp }

        _uiState.update {
            it.copy(
                conversations = summaries,
                activeMessages = activeMessages,
                activePeerAddress = activeAddress,
                activePeerName = activePeerName,
                isPeerTyping = activeAddress?.let { addr -> typingByPeer[addr] == true } ?: false
            )
        }
    }

    override fun onCleared() {
        typingStopJob?.cancel()
        discovery.stopObserving()
        chatService.release()
        super.onCleared()
    }
}
