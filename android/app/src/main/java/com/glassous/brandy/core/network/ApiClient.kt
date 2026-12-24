package com.glassous.brandy.core.network

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.lang.reflect.Type
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiException(val statusCode: Int, message: String, cause: Throwable? = null) : Exception(message, cause) {
    val isNetwork: Boolean get() = statusCode == 0
    val isUnauthorized: Boolean get() = statusCode == 401
}

class ApiClient(
    private val baseUrl: String,
    private val tokenProvider: () -> String?,
    private val onUnauthorized: () -> Unit,
) {
    val baseUrlValue: String get() = baseUrl

    fun tokenValue(): String? = tokenProvider()

    val gson: Gson = GsonBuilder().create()
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(130, TimeUnit.SECONDS)
        .writeTimeout(130, TimeUnit.SECONDS)
        .build()

    private val mediaJson = "application/json; charset=utf-8".toMediaType()

    private fun url(path: String): String = baseUrl.trimEnd('/') + path

    fun socketUrl(token: String): String =
        baseUrl.trimEnd('/').replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") +
            "/api/ws?token=" + java.net.URLEncoder.encode(token, "UTF-8")

    fun socketUrlWithTicket(ticket: String): String =
        baseUrl.trimEnd('/').replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") +
            "/api/ws?ticket=" + java.net.URLEncoder.encode(ticket, "UTF-8")

    suspend fun text(
        path: String,
        method: String = "GET",
        body: Any? = null,
        auth: Boolean = true,
        headers: Map<String, String> = emptyMap(),
    ): String {
        val token = if (auth) tokenProvider() else null
        val builder = Request.Builder().url(url(path))
        if (token != null) builder.header("Authorization", "Bearer $token")
        headers.forEach { (k, v) -> if (v.isNotBlank()) builder.header(k, v) }
        val payload = body?.let { gson.toJson(it).toRequestBody(mediaJson) }
        builder.method(method, when {
            payload != null -> payload
            method == "GET" || method == "DELETE" -> null
            else -> "{}".toRequestBody(mediaJson)
        })
        val call = http.newCall(builder.build())
        val response = call.await()
        response.use {
            val result = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                if (it.code == 401 && auth && token != null) onUnauthorized()
                throw ApiException(it.code, errorMessage(result, it.code))
            }
            return result
        }
    }

    private fun errorMessage(body: String, code: Int): String {
        val parsed = runCatching { gson.fromJson(body, Map::class.java)?.get("error") as? String }.getOrNull()
        return when {
            code == 401 -> "登录已失效，请重新登录"
            !parsed.isNullOrBlank() -> parsed
            code == 413 -> "内容过大"
            code >= 500 -> "服务暂时不可用，请稍后重试"
            else -> "请求失败 ($code)"
        }
    }

    suspend inline fun <reified T> get(path: String): T = decode(text(path), T::class.java)

    suspend inline fun <reified T> post(path: String, body: Any? = null): T = decode(text(path, "POST", body), T::class.java)

    suspend inline fun <reified T> put(path: String, body: Any? = null): T = decode(text(path, "PUT", body), T::class.java)

    suspend inline fun <reified T> delete(path: String): T = decode(text(path, "DELETE"), T::class.java)

    suspend fun getText(path: String): String = text(path)

    suspend fun getText(path: String, method: String, body: Any? = null): String = text(path, method, body)

    suspend fun postText(path: String, body: Any? = null): String = text(path, "POST", body)

    suspend fun putText(path: String, body: Any? = null): String = text(path, "PUT", body)

    suspend fun deleteText(path: String): String = text(path, "DELETE")

    suspend inline fun <reified T> getList(path: String): List<T> =
        decodeList(text(path), TypeToken.getParameterized(List::class.java, T::class.java).type)

    fun <T> decode(json: String, type: Class<T>): T = try {
        gson.fromJson(json, type) ?: throw ApiException(-1, "响应内容为空")
    } catch (e: JsonParseException) {
        throw ApiException(-1, "响应格式无效", e)
    } catch (e: RuntimeException) {
        throw ApiException(-1, "响应格式无效", e)
    }

    fun <T> decodeList(json: String, type: Type): List<T> = try {
        gson.fromJson<List<T>>(json, type) ?: emptyList()
    } catch (e: JsonParseException) {
        throw ApiException(-1, "响应格式无效", e)
    } catch (e: RuntimeException) {
        throw ApiException(-1, "响应格式无效", e)
    }

    fun <T> fromJson(json: String, type: Type): T = gson.fromJson(json, type)
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isCancelled) return
            val message = if (call.isCanceled()) "请求已取消" else "网络不可用，请检查连接后重试"
            continuation.resumeWithException(ApiException(0, message, e))
        }

        override fun onResponse(call: Call, response: Response) {
            continuation.resume(response)
        }
    })
}
