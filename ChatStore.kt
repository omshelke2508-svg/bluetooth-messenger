package com.bluechat.app.data

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lightweight local persistence for chat history and user settings.
 * Stores per-peer conversation threads in app-private storage so no external database
 * or network dependency is needed.
 */
class ChatStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val historyFile = File(context.filesDir, HISTORY_FILE_NAME)

    fun loadSettings(): BlueChatSettings {
        val defaultName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android Device"
        return BlueChatSettings(
            displayName = prefs.getString(KEY_DISPLAY_NAME, defaultName)
                ?.trim()
                ?.ifEmpty { defaultName }
                ?: defaultName,
            autoListen = prefs.getBoolean(KEY_AUTO_LISTEN, true)
        )
    }

    fun saveSettings(settings: BlueChatSettings) {
        prefs.edit()
            .putString(KEY_DISPLAY_NAME, settings.displayName.trim().take(40))
            .putBoolean(KEY_AUTO_LISTEN, settings.autoListen)
            .apply()
    }

    fun loadHistory(): StoredHistory {
        if (!historyFile.exists()) return StoredHistory()
        return try {
            val root = JSONObject(historyFile.readText(Charsets.UTF_8))
            val peerNames = mutableMapOf<String, String>()
            val namesJson = root.optJSONObject(KEY_PEER_NAMES)
            if (namesJson != null) {
                val keys = namesJson.keys()
                while (keys.hasNext()) {
                    val address = keys.next()
                    peerNames[address] = namesJson.optString(address, address)
                }
            }

            val threads = mutableMapOf<String, List<ChatMessage>>()
            val threadsJson = root.optJSONObject(KEY_THREADS)
            if (threadsJson != null) {
                val keys = threadsJson.keys()
                while (keys.hasNext()) {
                    val address = keys.next()
                    val array = threadsJson.optJSONArray(address) ?: continue
                    val list = mutableListOf<ChatMessage>()
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val status = runCatching {
                            MessageStatus.valueOf(item.optString("status", MessageStatus.SENT.name))
                        }.getOrDefault(MessageStatus.SENT)
                        // Convert any stuck SENDING messages from a previous crash/kill to FAILED
                        val restoredStatus = if (status == MessageStatus.SENDING) {
                            MessageStatus.FAILED
                        } else {
                            status
                        }
                        list.add(
                            ChatMessage(
                                id = item.optString("id"),
                                peerAddress = address,
                                senderName = item.optString("senderName"),
                                text = item.optString("text"),
                                timestamp = item.optLong("timestamp"),
                                isOutgoing = item.optBoolean("isOutgoing"),
                                status = restoredStatus
                            )
                        )
                    }
                    if (list.isNotEmpty()) {
                        threads[address] = list
                    }
                }
            }

            StoredHistory(threads = threads, peerNames = peerNames)
        } catch (_: Exception) {
            StoredHistory()
        }
    }

    fun saveHistory(
        threads: Map<String, List<ChatMessage>>,
        peerNames: Map<String, String>
    ) {
        try {
            val root = JSONObject()
            val namesJson = JSONObject()
            peerNames.forEach { (address, name) ->
                namesJson.put(address, name)
            }
            root.put(KEY_PEER_NAMES, namesJson)

            val threadsJson = JSONObject()
            threads.forEach { (address, messages) ->
                val trimmed = if (messages.size > MAX_MESSAGES_PER_THREAD) {
                    messages.takeLast(MAX_MESSAGES_PER_THREAD)
                } else {
                    messages
                }
                val array = JSONArray()
                trimmed.forEach { message ->
                    array.put(
                        JSONObject().apply {
                            put("id", message.id)
                            put("senderName", message.senderName)
                            put("text", message.text)
                            put("timestamp", message.timestamp)
                            put("isOutgoing", message.isOutgoing)
                            put("status", message.status.name)
                        }
                    )
                }
                threadsJson.put(address, array)
            }
            root.put(KEY_THREADS, threadsJson)

            val tmpFile = File(historyFile.parentFile, "$HISTORY_FILE_NAME.tmp")
            tmpFile.writeText(root.toString(), Charsets.UTF_8)
            if (!tmpFile.renameTo(historyFile)) {
                historyFile.writeText(root.toString(), Charsets.UTF_8)
                tmpFile.delete()
            }
        } catch (_: Exception) {
            // Keep UI responsive even if disk write fails temporarily.
        }
    }

    fun clearAllHistory() {
        runCatching {
            if (historyFile.exists()) historyFile.delete()
        }
    }

    data class StoredHistory(
        val threads: Map<String, List<ChatMessage>> = emptyMap(),
        val peerNames: Map<String, String> = emptyMap()
    )

    companion object {
        private const val PREFS_NAME = "bluechat_prefs"
        private const val HISTORY_FILE_NAME = "chat_history.json"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_AUTO_LISTEN = "auto_listen"
        private const val KEY_PEER_NAMES = "peerNames"
        private const val KEY_THREADS = "threads"
        private const val MAX_MESSAGES_PER_THREAD = 500
    }
}
