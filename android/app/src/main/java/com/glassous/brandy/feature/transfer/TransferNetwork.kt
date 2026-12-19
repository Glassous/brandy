package com.glassous.brandy.feature.transfer

import android.net.wifi.WifiManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.glassous.brandy.AppContainer
import kotlinx.coroutines.*
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import kotlin.concurrent.thread

internal fun uuid() = UUID.randomUUID().toString()

internal class TransferNetwork(
    private val app: AppContainer,
    private val account: String,
    private val scope: CoroutineScope,
    private val receive: (JSONObject, Boolean) -> Unit,
    private val packet: (String, ByteArray) -> Unit,
    private val disconnected: () -> Unit,
    private val failure: (String) -> Unit,
) {
    private var socket: WebSocket? = null
    private var reconnect: Job? = null
    private var refresh: Job? = null
    private var enabled = false
    private var attempts = 0
    private var lan: JSONObject? = null
    private var multicast: MulticastSocket? = null
    private var lock: WifiManager.MulticastLock? = null
    private val group = InetAddress.getByName("239.255.68.79")
    private val seen = mutableMapOf<String, Long>()
    lateinit var crypto: TransferCrypto
        private set
    lateinit var me: JSONObject
        private set

    fun initialize() {
        val alias = "brandy.transfer.$account"
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = if (ks.containsAlias(alias)) {
            KeyPair(ks.getCertificate(alias).publicKey, ks.getKey(alias, null) as java.security.PrivateKey)
        } else {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
                initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_AGREE_KEY)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).build())
                generateKeyPair()
            }
        }
        crypto = TransferCrypto(key)
        val cache = app.sessionStore.transfer()?.let(::JSONObject)?.takeIf { it.optString("account") == account }
        val device = cache?.optString("device")?.takeIf { it.isNotBlank() } ?: uuid()
        lan = cache?.optJSONObject("lan")
        me = obj("user" to account, "device" to device, "key" to crypto.exported, "relay" to true)
        rename(nickname)
    }

    private val prefs = app.appContext.getSharedPreferences("transfer", 0)
    val nickname get() = prefs.getString("name:$account", "").orEmpty()
    fun rename(value: String) {
        val clean = value.trim().filterNot { it.isISOControl() }.take(20)
        prefs.edit().putString("name:$account", clean).apply()
        val name = (if (clean.isEmpty()) "Android 手机" else "$clean · 手机") + " · " + me.getString("device").take(4)
        me.put("name", name)
        if (enabled) send(obj("type" to "rename", "name" to name))
    }

    fun enable(value: Boolean) {
        if (value == enabled) return
        enabled = value
        if (enabled) {
            connect()
            refresh = scope.launch {
                while (isActive) {
                    if (validLan()) {
                        try { broadcast("", obj("type" to "beacon")) } catch (_: Exception) { closeLan() }
                    } else closeLan()
                    delay(4000)
                }
            }
        } else {
            reconnect?.cancel()
            refresh?.cancel()
            socket?.cancel()
            socket = null
            closeLan()
            disconnected()
        }
    }

    private fun retry() {
        if (!enabled) return
        reconnect = scope.launch {
            delay(minOf(30000L, 1500L shl minOf(5, attempts++)))
            connect()
        }
    }

    private fun connect() {
        reconnect = scope.launch {
            try {
                val ticket = JSONObject(app.api.postText("/api/transfer/ticket")).getString("ticket")
                ensureActive()
                val url = app.api.baseUrlValue.trimEnd('/').replaceFirst("https:", "wss:")
                    .replaceFirst("http:", "ws:") + "/api/ws?channel=transfer"
                socket = app.api.http.newWebSocket(Request.Builder().url(url).build(), Listener(ticket))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { disconnected(); retry() }
        }
    }

    private inner class Listener(private val ticket: String) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            scope.launch {
                if (webSocket === socket)
                    webSocket.send(JSONObject(me.toString()).put("ticket", ticket).put("platform", "android").toString())
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (bytes.size !in 70..(FRAME + 69)) return
            scope.launch {
                if (socket === webSocket) packet(bytes.substring(0, 36).utf8(), bytes.toByteArray())
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            scope.launch {
                if (socket !== webSocket) return@launch
                try {
                    val msg = JSONObject(text)
                    if (msg.getString("type") == "hello") {
                        check(msg.getString("user") == account)
                        attempts = 0
                        lan = msg.optJSONObject("lan")
                        if (app.session.accountId == account) {
                            app.sessionStore.saveTransfer(obj("account" to account,
                                "device" to me.getString("device"), "lan" to lan).toString())
                        }
                    }
                    receive(msg, false)
                } catch (e: Exception) { failure(e.message ?: "信令解析失败") }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(webSocket)
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(webSocket)
        private fun lost(webSocket: WebSocket) {
            scope.launch {
                if (socket !== webSocket) return@launch
                socket = null
                disconnected()
                retry()
            }
        }
    }

    fun send(message: JSONObject): Boolean = socket?.send(message.toString()) == true
    fun sendFrame(data: ByteArray): Boolean = socket?.let {
        it.queueSize() < 8L * 1024 * 1024 && it.send(data.toByteString())
    } == true

    private fun validLan() = (lan?.optLong("expires") ?: 0L) > System.currentTimeMillis()

    fun broadcast(to: String, message: JSONObject) {
        check(enabled && validLan()) { "离线凭据已过期，请联网验证" }
        val body = obj("from" to me, "to" to to, "msg" to message,
            "time" to System.currentTimeMillis(), "nonce" to uuid())
        val bytes = TransferCrypto.seal(lan!!.getString("secret").unbase64(), body, "brandy-v1").toByteArray()
        require(bytes.size <= 48000) { "文件清单过长，请分批发送" }
        val channel = multicast ?: listen()
        channel.send(DatagramPacket(bytes, bytes.size, group, 41679))
    }

    @Suppress("DEPRECATION")
    private fun listen(): MulticastSocket {
        val channel = MulticastSocket(null)
        multicast = channel
        try {
            channel.reuseAddress = true
            channel.bind(InetSocketAddress(41679))
            channel.timeToLive = 1
            channel.joinGroup(group)
            lock = app.appContext.getSystemService(WifiManager::class.java)?.createMulticastLock("Brandy.transfer")
            lock?.acquire()
        } catch (e: Exception) { closeLan(); throw e }
        thread(isDaemon = true, name = "Brandy-LAN") {
            val buffer = ByteArray(48001)
            while (!channel.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                try { channel.receive(packet) } catch (_: Exception) { break }
                if (packet.length > 48000) continue
                val text = String(buffer, 0, packet.length, Charsets.US_ASCII)
                scope.launch {
                    if (channel !== multicast || !validLan()) return@launch
                    try {
                        val body = TransferCrypto.open(lan!!.getString("secret").unbase64(), text, "brandy-v1")
                        val from = body.getJSONObject("from")
                        val now = System.currentTimeMillis()
                        if (from.getString("user") != account || from.getString("device") == me.getString("device") ||
                            body.getString("to") !in listOf("", me.getString("device")) ||
                            body.getLong("time") !in now - 30000..now + 30000) return@launch
                        seen.entries.removeAll { it.value < now - 60000 }
                        if (seen.put(body.getString("nonce"), now) != null) return@launch
                        receive(body.getJSONObject("msg").put("from", from), true)
                    } catch (_: Exception) { /* Other accounts use the same multicast group. */ }
                }
            }
        }
        return channel
    }

    private fun closeLan() {
        multicast?.close()
        multicast = null
        lock?.let { if (it.isHeld) it.release() }
        lock = null
    }
}
