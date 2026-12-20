package com.bluechat.app.data

import org.json.JSONException
import org.json.JSONObject

/**
 * Newline-delimited JSON wire protocol shared by both BlueChat endpoints over RFCOMM.
 *
 * Each line is a single UTF-8 JSON object terminated by '\n'. Because JSON escapes control
 * characters (including embedded newlines inside chat messages), line framing is unambiguous
 * and safe for arbitrary Unicode text and emojis.
 */
sealed interface WirePacket {
    data class Hello(
        val displayName: String,
        val protocolVersion: Int = CURRENT_PROTOCOL_VERSION
    ) : WirePacket

    data class TextMessage(
        val id: String,
        val senderName: String,
        val text: String,
        val timestamp: Long
    ) : WirePacket

    data class Ack(val messageId: String) : WirePacket

    data class Typing(val isTyping: Boolean) : WirePacket

    data object Bye : WirePacket

    companion object {
        const val CURRENT_PROTOCOL_VERSION = 1
    }
}

object MessageProtocol {
    private const val KEY_TYPE = "type"
    private const val KEY_ID = "id"
    private const val KEY_NAME = "name"
    private const val KEY_TEXT = "text"
    private const val KEY_TIMESTAMP = "ts"
    private const val KEY_VERSION = "v"
    private const val KEY_TYPING = "typing"

    private const val TYPE_HELLO = "hello"
    private const val TYPE_MESSAGE = "message"
    private const val TYPE_ACK = "ack"
    private const val TYPE_TYPING = "typing"
    private const val TYPE_BYE = "bye"

    const val MAX_LINE_BYTES = 64 * 1024 // 64 KB safety bound per frame
    const val MAX_MESSAGE_LENGTH = 4000

    fun encode(packet: WirePacket): String {
        val json = JSONObject()
        when (packet) {
            is WirePacket.Hello -> {
                json.put(KEY_TYPE, TYPE_HELLO)
                json.put(KEY_NAME, packet.displayName.take(64))
                json.put(KEY_VERSION, packet.protocolVersion)
            }

            is WirePacket.TextMessage -> {
                json.put(KEY_TYPE, TYPE_MESSAGE)
                json.put(KEY_ID, packet.id)
                json.put(KEY_NAME, packet.senderName.take(64))
                json.put(KEY_TEXT, packet.text.take(MAX_MESSAGE_LENGTH))
                json.put(KEY_TIMESTAMP, packet.timestamp)
            }

            is WirePacket.Ack -> {
                json.put(KEY_TYPE, TYPE_ACK)
                json.put(KEY_ID, packet.messageId)
            }

            is WirePacket.Typing -> {
                json.put(KEY_TYPE, TYPE_TYPING)
                json.put(KEY_TYPING, packet.isTyping)
            }

            WirePacket.Bye -> {
                json.put(KEY_TYPE, TYPE_BYE)
            }
        }
        return json.toString() + "\n"
    }

    fun decode(rawLine: String): WirePacket? {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val json = JSONObject(trimmed)
            when (json.optString(KEY_TYPE)) {
                TYPE_HELLO -> {
                    val name = json.optString(KEY_NAME).trim().ifEmpty { "BlueChat Peer" }
                    val version = json.optInt(KEY_VERSION, 1)
                    WirePacket.Hello(displayName = name.take(64), protocolVersion = version)
                }

                TYPE_MESSAGE -> {
                    val id = json.optString(KEY_ID).takeIf { it.isNotBlank() } ?: return null
                    val text = json.optString(KEY_TEXT)
                    if (text.isEmpty()) return null
                    val senderName = json.optString(KEY_NAME).trim().ifEmpty { "BlueChat Peer" }
                    val timestamp = json.optLong(KEY_TIMESTAMP, System.currentTimeMillis())
                    WirePacket.TextMessage(
                        id = id,
                        senderName = senderName.take(64),
                        text = text.take(MAX_MESSAGE_LENGTH),
                        timestamp = timestamp
                    )
                }

                TYPE_ACK -> {
                    val id = json.optString(KEY_ID).takeIf { it.isNotBlank() } ?: return null
                    WirePacket.Ack(messageId = id)
                }

                TYPE_TYPING -> {
                    WirePacket.Typing(isTyping = json.optBoolean(KEY_TYPING, false))
                }

                TYPE_BYE -> WirePacket.Bye
                else -> null
            }
        } catch (_: JSONException) {
            null
        }
    }
}
