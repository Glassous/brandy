package com.glassous.brandy.core.realtime

import com.glassous.brandy.core.network.ApiClient
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import kotlin.random.Random

enum class ConnectionState { Disconnected, Connecting, Connected, Reconnecting }

data class RealtimeEvent(val name: String, val data: JsonObject?)

class RealtimeClient(
    private val api: ApiClient,
    private val scope: CoroutineScope,
    private val onUnauthorized: () -> Unit,
) {
    private val http = api.http.newBuilder().pingInterval(20, TimeUnit.SECONDS).build()
    private val _state = MutableStateFlow(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state
    val events = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 128)

    @Volatile private var token: String? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var attempts = 0
    private var reconnectJob: Job? = null
    private var connectJob: Job? = null

    fun connect(newToken: String) {
        if (newToken == token && socket != null) return
        disconnect()
        token = newToken
        attempts = 0
        open()
    }

    fun disconnect() {
        token = null
        connectJob?.cancel()
        connectJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        val old = socket
        socket = null
        old?.close(1000, "logout")
        _state.value = ConnectionState.Disconnected
    }

    fun send(text: String): Boolean = socket?.send(text) == true

    fun sendTyping(receiverId: String, isTyping: Boolean) {
        if (receiverId.isBlank()) return
        val payload = JsonObject().apply {
            addProperty("event", "typing")
            add("data", JsonObject().apply {
                addProperty("receiver_id", receiverId)
                addProperty("is_typing", isTyping)
            })
        }
        send(payload.toString())
    }

    fun sendReadReceipt(friendId: String) {
        if (friendId.isBlank()) return
        val payload = JsonObject().apply {
            addProperty("event", "read_receipt")
            add("data", JsonObject().apply {
                addProperty("friend_id", friendId)
            })
        }
        send(payload.toString())
    }

    private fun open() {
        val current = token ?: return
        _state.value = if (attempts == 0) ConnectionState.Connecting else ConnectionState.Reconnecting
        connectJob?.cancel()
        connectJob = scope.launch {
            // Prefer single-use ticket so JWT never appears in WebSocket URL access logs
            val wsUrl = runCatching {
                val raw = api.postText("/api/ws/ticket")
                val ticket = api.gson.fromJson(raw, JsonObject::class.java)?.get("ticket")?.asString.orEmpty()
                if (ticket.isNotBlank()) api.socketUrlWithTicket(ticket) else api.socketUrl(current)
            }.getOrElse {
                if (it is com.glassous.brandy.core.network.ApiException && it.isUnauthorized) {
                    onUnauthorized()
                    return@launch
                }
                api.socketUrl(current)
            }
            if (token != current) return@launch
            val ws = http.newWebSocket(
                okhttp3.Request.Builder().url(wsUrl).build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        if (socket !== webSocket) return
                        attempts = 0
                        _state.value = ConnectionState.Connected
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (socket !== webSocket) return
                        // Support both single JSON frames and legacy newline-delimited merged frames
                        for (line in text.split('\n')) {
                            val trimmed = line.trim()
                            if (trimmed.isEmpty()) continue
                            val parsed = runCatching { api.gson.fromJson(trimmed, JsonObject::class.java) }.getOrNull() ?: continue
                            val name = parsed.get("event")?.asString.orEmpty()
                            if (name.isBlank()) continue
                            val data = parsed.getAsJsonObject("data")
                            if (name == "error" && data?.get("message")?.asString?.contains("token", true) == true) {
                                onUnauthorized()
                                return
                            }
                            events.tryEmit(RealtimeEvent(name, data))
                        }
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (socket !== webSocket) return
                        socket = null
                        scheduleReconnect()
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (socket !== webSocket) return
                        socket = null
                        if (response?.code == 401) {
                            onUnauthorized()
                            return
                        }
                        scheduleReconnect()
                    }
                },
            )
            socket = ws
        }
    }

    private fun scheduleReconnect() {
        if (token == null) return
        reconnectJob?.cancel()
        val wait = minOf(30_000L, 1_000L shl minOf(attempts, 5)) + Random.nextLong(0, 600)
        attempts++
        _state.value = ConnectionState.Reconnecting
        reconnectJob = scope.launch {
            delay(wait)
            if (token != null && socket == null) open()
        }
    }
}
