package com.glassous.brandy

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object BrandyApi {
    private val base = BuildConfig.API_BASE.trimEnd('/')
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(130, TimeUnit.SECONDS).writeTimeout(130, TimeUnit.SECONDS).build()
    private val json = "application/json; charset=utf-8".toMediaType()

    fun socket(token: String, onConnected: (WebSocket) -> Unit, onEvent: () -> Unit, onDisconnected: (WebSocket) -> Unit): WebSocket {
        val url = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/api/ws?token=" + java.net.URLEncoder.encode(token, "UTF-8")
        val main = Handler(Looper.getMainLooper())
        return client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { main.post { onConnected(webSocket) } }
            override fun onMessage(webSocket: WebSocket, text: String) { main.post { onEvent() } }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { main.post { onDisconnected(webSocket) } }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { main.post { onDisconnected(webSocket) } }
        })
    }

    suspend fun get(path: String, token: String? = null): String = request(path, token, method = "GET")

    suspend fun request(path: String, token: String? = null, body: JSONObject? = null, method: String = "POST"): String = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(base + path)
        if (token != null) builder.header("Authorization", "Bearer $token")
        if (body != null || method != "POST") builder.method(method, body?.toString()?.toRequestBody(json))
        client.newCall(builder.build()).execute().use { response ->
            val result = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching { JSONObject(result).optString("error") }.getOrDefault("")
                error(message.ifBlank { "请求失败 (${response.code})" })
            }
            result
        }
    }
}

internal object SecureSession {
    private const val alias = "brandy.session"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun save(context: Context, token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encoded = Base64.encodeToString(cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        context.getSharedPreferences("session", Context.MODE_PRIVATE).edit().putString("token", encoded).apply()
    }
    fun load(context: Context): String? = runCatching {
        val encoded = context.getSharedPreferences("session", Context.MODE_PRIVATE).getString("token", null) ?: return null
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }
        cipher.doFinal(bytes.copyOfRange(12, bytes.size)).toString(Charsets.UTF_8)
    }.getOrNull()
    fun clear(context: Context) { context.getSharedPreferences("session", Context.MODE_PRIVATE).edit().clear().apply() }
}

