package com.glassous.brandy

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.glassous.brandy.core.network.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Direct COS upload. Multipart/resume and background transfer are still required. */
internal object CosUpload {
    private val client = OkHttpClient.Builder().writeTimeout(120, TimeUnit.SECONDS).build()
    private const val CHAT_MAX_SIZE = 100L * 1024 * 1024
    data class LocalFile(val name: String, val size: Long, val mime: String)
    data class Uploaded(val name: String, val size: Long, val mime: String, val url: String, val key: String)

    suspend fun inspect(context: Context, uri: Uri): LocalFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            check(cursor.moveToFirst()) { "无法读取文件信息" }
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
            val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else -1L
            LocalFile(name ?: "file", size, mime)
        } ?: error("无法读取文件信息")
    }

    fun requireChatSize(size: Long) {
        require(size in 1..CHAT_MAX_SIZE) { "聊天文件须非空、大小已知且不超过 100 MiB" }
    }

    suspend fun upload(
        context: Context,
        uri: Uri,
        api: ApiClient,
        parentId: String,
        chat: Boolean = false,
        onProgress: ((Int) -> Unit)? = null,
    ): Uploaded {
        val resolver = context.contentResolver
        val (name, size, mimeString) = inspect(context, uri)
        if (chat) requireChatSize(size)
        else require(size in 1..5_368_709_120L) { "当前仅支持上传大小已知且不超过 5 GiB 的非空文件" }
        val credential = JSONObject(api.text(if (chat) "/api/chat/upload-credential" else "/api/disk/upload-credential", "POST",
            mapOf("filename" to name, "size" to size, "parent_id" to parentId)))
        val bucket = credential.getString("bucket")
        val region = credential.getString("region")
        val key = credential.getString("cosKey")
        require(bucket.matches(Regex("[a-z0-9-]+")) && region.matches(Regex("[a-z0-9-]+"))) { "存储配置无效" }
        require(key.matches(Regex("[a-zA-Z0-9/._-]+"))) { "文件路径无效" }
        val host = "$bucket.cos.$region.myqcloud.com"
        val temp = credential.getJSONObject("credentials")
        val session = temp.getString("sessionToken")
        val start = credential.getLong("startTime")
        val end = credential.getLong("expiredTime")
        val auth = authorization(host, key, temp.getString("tmpSecretId"), temp.getString("tmpSecretKey"), session, start, end)
        val mime = mimeString.toMediaTypeOrNull()
        val body = object : RequestBody() {
            override fun contentType(): MediaType? = mime
            override fun contentLength(): Long = size
            override fun writeTo(sink: BufferedSink) {
                val stream = resolver.openInputStream(uri) ?: error("无法读取文件")
                stream.source().use { source ->
                    if (onProgress == null) {
                        sink.writeAll(source)
                    } else {
                        var written = 0L
                        var reported = 0
                        while (true) {
                            val count = source.read(sink.buffer, 64 * 1024L)
                            if (count == -1L) break
                            sink.emitCompleteSegments()
                            written += count
                            val progress = (written * 100 / size).coerceAtMost(99).toInt()
                            if (progress > reported) {
                                reported = progress
                                onProgress(progress)
                            }
                        }
                    }
                }
            }
        }
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url("https://$host/$key").header("Authorization", auth)
                .header("x-cos-security-token", session).put(body).build()
            client.newCall(request).execute().use { response -> if (!response.isSuccessful) throw com.glassous.brandy.core.network.ApiException(response.code, "上传失败 (${response.code})") }
        }
        val url = credential.getString("url")
        if (!chat) api.text("/api/disk/upload-complete", "POST", mapOf(
            "filename" to name, "size" to size, "parent_id" to parentId, "cos_key" to key, "url" to url,
        ))
        return Uploaded(name, size, mimeString, url, key)
    }

    internal fun authorization(host: String, key: String, secretId: String, secretKey: String, session: String, start: Long, end: Long): String {
        val time = "$start;$end"
        val headers = "host=${encode(host)}&x-cos-security-token=${encode(session)}"
        val httpString = "put\n/${key.lowercase()}\n\n$headers\n"
        val signString = "sha1\n$time\n${sha1(httpString)}\n"
        val signature = hmac(hmac(secretKey, time), signString)
        return "q-sign-algorithm=sha1&q-ak=$secretId&q-sign-time=$time&q-key-time=$time&q-header-list=host;x-cos-security-token&q-url-param-list=&q-signature=$signature"
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20").replace("%7E", "~").replace("*", "%2A")
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private fun sha1(value: String) = hex(MessageDigest.getInstance("SHA-1").digest(value.toByteArray(Charsets.UTF_8)))
    private fun hmac(key: String, value: String): String {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA1"))
        return hex(mac.doFinal(value.toByteArray(Charsets.UTF_8)))
    }
}
