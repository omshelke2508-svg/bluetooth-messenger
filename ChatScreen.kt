package com.bluechat.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bluechat.app.data.ChatMessage
import com.bluechat.app.data.ConnectionState
import com.bluechat.app.data.MessageProtocol
import com.bluechat.app.data.MessageStatus
import com.bluechat.app.ui.BlueChatUiState
import com.bluechat.app.ui.components.AvatarBadge
import com.bluechat.app.ui.components.formatMessageTime
import com.bluechat.app.ui.theme.ConnectedGreen
import com.bluechat.app.ui.theme.ConnectedGreenDark

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    uiState: BlueChatUiState,
    peerAddress: String,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSendMessage: (String) -> Unit,
    onComposerChanged: (String) -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onClearChat: () -> Unit
) {
    val isConnectedToThisPeer = uiState.connectionState is ConnectionState.Connected &&
        uiState.connectionState.device.address == peerAddress
    val isConnectingToThisPeer = uiState.connectionState is ConnectionState.Connecting &&
        uiState.connectionState.device.address == peerAddress
    val onlineColor = if (isSystemInDarkTheme()) ConnectedGreenDark else ConnectedGreen

    var draft by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.activeMessages.size) {
        if (uiState.activeMessages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.activeMessages.lastIndex)
        }
    }

    val sendDraft = {
        val text = draft.trim()
        if (text.isNotEmpty() && isConnectedToThisPeer) {
            onSendMessage(text)
            draft = ""
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AvatarBadge(
                            name = uiState.activePeerName.ifEmpty { peerAddress },
                            size = 38.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = uiState.activePeerName.ifEmpty { peerAddress },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val statusText = when {
                                isConnectedToThisPeer && uiState.isPeerTyping -> "typing..."
                                isConnectedToThisPeer -> "Connected"
                                isConnectingToThisPeer -> "Connecting..."
                                else -> "Offline"
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isConnectedToThisPeer -> onlineColor
                                                isConnectingToThisPeer -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                            }
                                        )
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isConnectedToThisPeer && uiState.isPeerTyping) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More options"
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            if (isConnectedToThisPeer) {
                                DropdownMenuItem(
                                    text = { Text("Disconnect") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.LinkOff, contentDescription = null)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDisconnect()
                                    }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Reconnect") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onReconnect()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Clear chat") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onClearChat()
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                AnimatedVisibility(visible = !isConnectedToThisPeer) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isConnectingToThisPeer) {
                                    "Reconnecting over Bluetooth..."
                                } else {
                                    "Disconnected. Reconnect to send messages."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            if (!isConnectingToThisPeer) {
                                TextButton(onClick = onReconnect) {
                                    Text("Reconnect")
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    TextField(
                        value = draft,
                        onValueChange = {
                            if (it.length <= MessageProtocol.MAX_MESSAGE_LENGTH) {
                                draft = it
                                onComposerChanged(it)
                            }
                        },
                        enabled = isConnectedToThisPeer,
                        placeholder = {
                            Text(
                                if (isConnectedToThisPeer) "Message" else "Offline"
                            )
                        },
                        modifier = Modifier.weight(1f),
                        maxLines = 4,
                        shape = RoundedCornerShape(24.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Send
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = { sendDraft() }
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    val canSend = isConnectedToThisPeer && draft.trim().isNotEmpty()
                    IconButton(
                        onClick = sendDraft,
                        enabled = canSend,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send",
                            tint = if (canSend) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        if (uiState.activeMessages.isEmpty()) {
            EmptyChatPlaceholder(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                peerName = uiState.activePeerName.ifEmpty { peerAddress },
                isConnected = isConnectedToThisPeer,
                onQuickReply = { reply -> onSendMessage(reply) }
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = uiState.activeMessages,
                    key = { it.id }
                ) { message ->
                    MessageBubble(message = message)
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isOutgoing = message.isOutgoing
    val bubbleColor = if (isOutgoing) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surface
    }
    val textColor = if (isOutgoing) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val metaColor = if (isOutgoing) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isOutgoing) 18.dp else 4.dp,
        bottomEnd = if (isOutgoing) 4.dp else 18.dp
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = bubbleColor,
            shape = shape,
            tonalElevation = if (isOutgoing) 0.dp else 1.dp,
            modifier = Modifier.widthIn(max = 290.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatMessageTime(message.timestamp),
                        style = MaterialTheme.typography.bodySmall,
                        color = metaColor
                    )
                    if (isOutgoing) {
                        val statusIcon = when (message.status) {
                            MessageStatus.SENDING -> Icons.Rounded.Schedule
                            MessageStatus.SENT -> Icons.Rounded.Done
                            MessageStatus.DELIVERED -> Icons.Rounded.DoneAll
                            MessageStatus.FAILED -> Icons.Rounded.ErrorOutline
                        }
                        val statusTint = if (message.status == MessageStatus.FAILED) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            metaColor
                        }
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = message.status.name,
                            tint = statusTint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyChatPlaceholder(
    modifier: Modifier = Modifier,
    peerName: String,
    isConnected: Boolean,
    onQuickReply: (String) -> Unit
) {
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AvatarBadge(name = peerName, size = 64.dp)
        Spacer(Modifier.height(14.dp))
        Text(
            text = if (isConnected) "Connected to $peerName" else peerName,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (isConnected) {
                "Send your first offline Bluetooth message below."
            } else {
                "No messages saved yet."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (isConnected) {
            Spacer(Modifier.height(18.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Hi!", "Can you see this?", "Connected!").forEach { suggestion ->
                    SuggestionChip(
                        onClick = { onQuickReply(suggestion) },
                        label = { Text(suggestion) }
                    )
                }
            }
        }
    }
}
