package com.bluechat.app.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.bluechat.app.data.ConnectionState
import com.bluechat.app.data.MessageProtocol
import com.bluechat.app.data.PeerDevice
import com.bluechat.app.data.WirePacket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong

sealed interface TransportEvent {
    data class PeerHello(val peerAddress: String, val displayName: String) : TransportEvent
    data class MessageReceived(val peerAddress: String, val packet: WirePacket.TextMessage) : TransportEvent
    data class AckReceived(val peerAddress: String, val messageId: String) : TransportEvent
    data class TypingChanged(val peerAddress: String, val isTyping: Boolean) : TransportEvent
    data class OutgoingWriteSucceeded(val messageId: String) : TransportEvent
    data class OutgoingWriteFailed(val messageId: String) : TransportEvent
    data class PeerDisconnected(val peerAddress: String, val byPeer: Boolean) : TransportEvent
}

/**
 * Manages Bluetooth Classic RFCOMM server/client sockets, connection lifecycle,
 * and framed UTF-8 JSON packet exchange on background coroutines.
 */
class BluetoothChatService(
    private val context: Context,
    private val adapterProvider: () -> BluetoothAdapter?,
    private val localDisplayNameProvider: () -> String,
    private val autoListenProvider: () -> Boolean
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<TransportEvent> = _events.asSharedFlow()

    private val sessionCounter = AtomicLong(0)
    @Volatile private var activeSessionId: Long = 0L

    @Volatile private var serverSocket: BluetoothServerSocket? = null
    @Volatile private var activeSocket: BluetoothSocket? = null
    @Volatile private var outgoingChannel: Channel<OutgoingFrame>? = null

    private var acceptJob: Job? = null
    private var connectJob: Job? = null
    private var sessionJob: Job? = null

    private data class OutgoingFrame(
        val encoded: String,
        val relatedMessageId: String? = null
    )

    @Synchronized
    fun startListening() {
        val adapter = adapterProvider()
        if (adapter == null) {
            _connectionState.value = ConnectionState.BluetoothUnavailable
            return
        }
        if (!BluetoothPermissionHelper.hasConnectPermission(context)) {
            _connectionState.value = ConnectionState.PermissionRequired
            return
        }
        if (!adapter.isEnabled) {
            _connectionState.value = ConnectionState.BluetoothDisabled
            return
        }
        // Do not interrupt an active or outgoing connection.
        val current = _connectionState.value
        if (current is ConnectionState.Connected || current is ConnectionState.Connecting) {
            return
        }
        if (acceptJob?.isActive == true && current is ConnectionState.Listening) {
            return
        }

        stopAcceptOnly()
        val mySessionId = sessionCounter.incrementAndGet()
        activeSessionId = mySessionId
        _connectionState.value = ConnectionState.Listening

        acceptJob = scope.launch {
            var localServer: BluetoothServerSocket? = null
            try {
                localServer = adapter.listenUsingRfcommWithServiceRecord(
                    BluetoothConstants.SERVICE_NAME,
                    BluetoothConstants.APP_UUID
                )
                serverSocket = localServer

                while (isActive && activeSessionId == mySessionId) {
                    val acceptedSocket = try {
                        localServer.accept()
                    } catch (_: IOException) {
                        break
                    } ?: continue

                    // Accept succeeded — close server socket while chatting 1-to-1.
                    closeQuietly(localServer)
                    serverSocket = null

                    val peer = acceptedSocket.remoteDevice.toPeer(context)
                    onSocketEstablished(acceptedSocket, peer)
                    break
                }
            } catch (_: SecurityException) {
                if (activeSessionId == mySessionId) {
                    _connectionState.value = ConnectionState.PermissionRequired
                }
            } catch (e: IOException) {
                if (activeSessionId == mySessionId) {
                    _connectionState.value = ConnectionState.Error(
                        message = e.message ?: "Unable to listen for incoming Bluetooth connections."
                    )
                }
            } finally {
                closeQuietly(localServer)
                if (serverSocket === localServer) {
                    serverSocket = null
                }
            }
        }
    }

    @Synchronized
    fun connect(device: BluetoothDevice, fallbackPeer: PeerDevice) {
        val adapter = adapterProvider()
        if (adapter == null) {
            _connectionState.value = ConnectionState.BluetoothUnavailable
            return
        }
        if (!BluetoothPermissionHelper.hasConnectPermission(context)) {
            _connectionState.value = ConnectionState.PermissionRequired
            return
        }
        if (!adapter.isEnabled) {
            _connectionState.value = ConnectionState.BluetoothDisabled
            return
        }

        tearDownConnection(sendBye = false)
        stopAcceptOnly()

        val mySessionId = sessionCounter.incrementAndGet()
        activeSessionId = mySessionId
        _connectionState.value = ConnectionState.Connecting(fallbackPeer)

        connectJob = scope.launch {
            var clientSocket: BluetoothSocket? = null
            try {
                if (BluetoothPermissionHelper.hasScanPermission(context)) {
                    runCatching { adapter.cancelDiscovery() }
                }

                clientSocket = device.createRfcommSocketToServiceRecord(BluetoothConstants.APP_UUID)
                clientSocket.connect()

                if (!isActive || activeSessionId != mySessionId) {
                    closeQuietly(clientSocket)
                    return@launch
                }

                val peer = device.toPeer(context, fallbackPeer)
                onSocketEstablished(clientSocket, peer)
            } catch (ce: CancellationException) {
                closeQuietly(clientSocket)
                throw ce
            } catch (_: SecurityException) {
                closeQuietly(clientSocket)
                if (activeSessionId == mySessionId) {
                    _connectionState.value = ConnectionState.PermissionRequired
                }
            } catch (_: IOException) {
                closeQuietly(clientSocket)
                if (activeSessionId == mySessionId) {
                    _connectionState.value = ConnectionState.Error(
                        message = "Could not connect to ${fallbackPeer.name}. Make sure BlueChat is open on that device.",
                        lastDevice = fallbackPeer
                    )
                    if (autoListenProvider()) {
                        // Keep accepting incoming requests from the other phone without hiding the error immediately.
                        startBackgroundAcceptAfterError()
                    }
                }
            }
        }
    }

    private fun startBackgroundAcceptAfterError() {
        val adapter = adapterProvider() ?: return
        if (!adapter.isEnabled || !BluetoothPermissionHelper.hasConnectPermission(context)) return
        stopAcceptOnly()
        val errorSessionId = activeSessionId
        acceptJob = scope.launch {
            var localServer: BluetoothServerSocket? = null
            try {
                localServer = adapter.listenUsingRfcommWithServiceRecord(
                    BluetoothConstants.SERVICE_NAME,
                    BluetoothConstants.APP_UUID
                )
                serverSocket = localServer
                val accepted = localServer.accept() ?: return@launch
                if (activeSessionId != errorSessionId) {
                    closeQuietly(accepted)
                    return@launch
                }
                closeQuietly(localServer)
                serverSocket = null
                val peer = accepted.remoteDevice.toPeer(context)
                onSocketEstablished(accepted, peer)
            } catch (_: Exception) {
                // Ignore background accept failure while displaying connection error.
            } finally {
                closeQuietly(localServer)
                if (serverSocket === localServer) serverSocket = null
            }
        }
    }

    @Synchronized
    private fun onSocketEstablished(socket: BluetoothSocket, peer: PeerDevice) {
        val mySessionId = sessionCounter.incrementAndGet()
        activeSessionId = mySessionId
        activeSocket = socket

        val channel = Channel<OutgoingFrame>(capacity = Channel.BUFFERED)
        outgoingChannel = channel

        _connectionState.value = ConnectionState.Connected(
            device = peer,
            peerDisplayName = peer.name
        )

        // Immediately advertise our local display name.
        channel.trySend(
            OutgoingFrame(
                encoded = MessageProtocol.encode(WirePacket.Hello(localDisplayNameProvider()))
            )
        )

        sessionJob = scope.launch {
            var disconnectedByPeer = false

            val writerJob = launch {
                try {
                    val output = socket.outputStream
                    for (frame in channel) {
                        try {
                            output.write(frame.encoded.toByteArray(Charsets.UTF_8))
                            output.flush()
                            frame.relatedMessageId?.let { id ->
                                _events.tryEmit(TransportEvent.OutgoingWriteSucceeded(id))
                            }
                        } catch (_: IOException) {
                            frame.relatedMessageId?.let { id ->
                                _events.tryEmit(TransportEvent.OutgoingWriteFailed(id))
                            }
                            break
                        }
                    }
                } catch (_: Exception) {
                    // Socket closed.
                }
            }

            try {
                val input = socket.inputStream
                while (isActive && activeSessionId == mySessionId) {
                    val line = readLineBounded(input, MessageProtocol.MAX_LINE_BYTES) ?: break
                    when (val packet = MessageProtocol.decode(line)) {
                        is WirePacket.Hello -> {
                            val current = _connectionState.value
                            if (current is ConnectionState.Connected) {
                                _connectionState.value = current.copy(
                                    peerDisplayName = packet.displayName
                                )
                            }
                            _events.tryEmit(
                                TransportEvent.PeerHello(
                                    peerAddress = peer.address,
                                    displayName = packet.displayName
                                )
                            )
                        }

                        is WirePacket.TextMessage -> {
                            _events.tryEmit(
                                TransportEvent.MessageReceived(
                                    peerAddress = peer.address,
                                    packet = packet
                                )
                            )
                            // Send delivery acknowledgement back immediately.
                            channel.trySend(
                                OutgoingFrame(
                                    encoded = MessageProtocol.encode(WirePacket.Ack(packet.id))
                                )
                            )
                        }

                        is WirePacket.Ack -> {
                            _events.tryEmit(
                                TransportEvent.AckReceived(
                                    peerAddress = peer.address,
                                    messageId = packet.messageId
                                )
                            )
                        }

                        is WirePacket.Typing -> {
                            _events.tryEmit(
                                TransportEvent.TypingChanged(
                                    peerAddress = peer.address,
                                    isTyping = packet.isTyping
                                )
                            )
                        }

                        WirePacket.Bye -> {
                            disconnectedByPeer = true
                            break
                        }

                        null -> {
                            // Ignore unrecognized or malformed packets safely.
                        }
                    }
                }
            } catch (_: IOException) {
                // Connection closed or out of range.
            } finally {
                channel.close()
                writerJob.cancel()
                closeQuietly(socket)

                if (activeSessionId == mySessionId) {
                    activeSocket = null
                    outgoingChannel = null
                    _events.tryEmit(
                        TransportEvent.PeerDisconnected(
                            peerAddress = peer.address,
                            byPeer = disconnectedByPeer
                        )
                    )
                    val adapter = adapterProvider()
                    when {
                        adapter == null -> _connectionState.value = ConnectionState.BluetoothUnavailable
                        !BluetoothPermissionHelper.hasConnectPermission(context) ->
                            _connectionState.value = ConnectionState.PermissionRequired
                        !adapter.isEnabled -> _connectionState.value = ConnectionState.BluetoothDisabled
                        autoListenProvider() -> {
                            _connectionState.value = ConnectionState.Idle
                            startListening()
                        }
                        else -> _connectionState.value = ConnectionState.Idle
                    }
                }
            }
        }
    }

    fun sendMessage(packet: WirePacket.TextMessage): Boolean {
        val channel = outgoingChannel ?: return false
        return channel.trySend(
            OutgoingFrame(
                encoded = MessageProtocol.encode(packet),
                relatedMessageId = packet.id
            )
        ).isSuccess
    }

    fun sendTyping(isTyping: Boolean) {
        outgoingChannel?.trySend(
            OutgoingFrame(encoded = MessageProtocol.encode(WirePacket.Typing(isTyping)))
        )
    }

    fun sendHelloUpdate(displayName: String) {
        outgoingChannel?.trySend(
            OutgoingFrame(encoded = MessageProtocol.encode(WirePacket.Hello(displayName)))
        )
    }

    @Synchronized
    fun disconnect(resumeListening: Boolean = autoListenProvider()) {
        tearDownConnection(sendBye = true)
        stopAcceptOnly()
        val adapter = adapterProvider()
        when {
            adapter == null -> _connectionState.value = ConnectionState.BluetoothUnavailable
            !BluetoothPermissionHelper.hasConnectPermission(context) ->
                _connectionState.value = ConnectionState.PermissionRequired
            !adapter.isEnabled -> _connectionState.value = ConnectionState.BluetoothDisabled
            resumeListening -> {
                _connectionState.value = ConnectionState.Idle
                startListening()
            }
            else -> _connectionState.value = ConnectionState.Idle
        }
    }

    @Synchronized
    fun updateEnvironmentState(
        hasAdapter: Boolean,
        hasPermissions: Boolean,
        isBluetoothEnabled: Boolean
    ) {
        when {
            !hasAdapter -> {
                stopAll()
                _connectionState.value = ConnectionState.BluetoothUnavailable
            }

            !hasPermissions -> {
                stopAll()
                _connectionState.value = ConnectionState.PermissionRequired
            }

            !isBluetoothEnabled -> {
                stopAll()
                _connectionState.value = ConnectionState.BluetoothDisabled
            }

            else -> {
                val state = _connectionState.value
                if (state is ConnectionState.BluetoothUnavailable ||
                    state is ConnectionState.PermissionRequired ||
                    state is ConnectionState.BluetoothDisabled ||
                    state is ConnectionState.Idle
                ) {
                    _connectionState.value = ConnectionState.Idle
                    if (autoListenProvider()) {
                        startListening()
                    }
                }
            }
        }
    }

    @Synchronized
    private fun stopAcceptOnly() {
        acceptJob?.cancel()
        acceptJob = null
        closeQuietly(serverSocket)
        serverSocket = null
    }

    @Synchronized
    private fun tearDownConnection(sendBye: Boolean) {
        val currentChannel = outgoingChannel
        val currentSocket = activeSocket

        // Advance session id so finalizing coroutines don't emit stale events.
        activeSessionId = sessionCounter.incrementAndGet()

        connectJob?.cancel()
        connectJob = null

        sessionJob?.cancel()
        sessionJob = null

        currentChannel?.close()
        outgoingChannel = null
        activeSocket = null

        if (currentSocket != null) {
            if (sendBye) {
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        val byeBytes = MessageProtocol.encode(WirePacket.Bye).toByteArray(Charsets.UTF_8)
                        currentSocket.outputStream.apply {
                            write(byeBytes)
                            flush()
                        }
                    }
                    closeQuietly(currentSocket)
                }
            } else {
                closeQuietly(currentSocket)
            }
        }
    }

    @Synchronized
    private fun stopAll() {
        tearDownConnection(sendBye = false)
        stopAcceptOnly()
    }

    fun release() {
        stopAll()
        scope.cancel()
    }

    private fun readLineBounded(input: InputStream, maxBytes: Int): String? {
        val buffer = ByteArrayOutputStream(256)
        while (true) {
            val next = input.read()
            if (next == -1) {
                return if (buffer.size() == 0) null else buffer.toString(Charsets.UTF_8.name())
            }
            if (next == '\n'.code) {
                return buffer.toString(Charsets.UTF_8.name())
            }
            if (next == '\r'.code) {
                continue
            }
            if (buffer.size() < maxBytes) {
                buffer.write(next)
            } else {
                // Drain until newline and discard oversized frame safely.
                while (true) {
                    val discard = input.read()
                    if (discard == -1 || discard == '\n'.code) break
                }
                return ""
            }
        }
    }

    private fun BluetoothDevice.toPeer(
        context: Context,
        fallback: PeerDevice? = null
    ): PeerDevice {
        val name = if (BluetoothPermissionHelper.hasConnectPermission(context)) {
            runCatching { this.name?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()
        } else {
            null
        }
        val paired = if (BluetoothPermissionHelper.hasConnectPermission(context)) {
            runCatching { bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)
        } else {
            fallback?.isPaired ?: false
        }
        return PeerDevice(
            name = name ?: fallback?.name ?: "Bluetooth Device",
            address = address,
            isPaired = paired
        )
    }

    private fun closeQuietly(socket: BluetoothSocket?) {
        try {
            socket?.close()
        } catch (_: IOException) {
            // Ignored.
        }
    }

    private fun closeQuietly(server: BluetoothServerSocket?) {
        try {
            server?.close()
        } catch (_: IOException) {
            // Ignored.
        }
    }
}
