package com.glassous.brandy.ui.components.preview

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.glassous.brandy.BuildConfig
import com.glassous.brandy.feature.preview.media.PreviewProgressStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * 真正的「用默认应用打开」工具：
 * - 本地 URI：附带精准 MIME 类型与 `FLAG_GRANT_READ_URI_PERMISSION` 直接调用 `ACTION_VIEW`（尊重系统默认应用）
 * - 远程文件：流式缓存至 `cacheDir/external_open/`（同文件复用 + LRU 裁剪），通过 `FileProvider` 暴露安全 `content://` URI 后唤起对应默认 App（非浏览器）
 */
internal object ExternalFileOpener {

    fun openLocalUri(
        context: Context,
        uri: Uri,
        fileName: String,
        forceChooser: Boolean = false,
    ): Boolean {
        val mime = MimeResolver.resolve(fileName)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            val target = if (forceChooser) Intent.createChooser(viewIntent, "选择打开方式") else viewIntent
            context.startActivity(target)
            true
        }.getOrElse {
            // 若精准 MIME 无匹配应用，降级尝试 */* 选择器
            runCatching {
                val fallback = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "*/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(fallback, "选择打开方式"))
                true
            }.getOrElse {
                Toast.makeText(context, "没有可打开此文件的应用", Toast.LENGTH_SHORT).show()
                false
            }
        }
    }

    suspend fun prepareAndOpenRemote(
        context: Context,
        url: String,
        fileName: String,
        expectedSize: Long,
        http: OkHttpClient,
        progressStore: PreviewProgressStore,
        forceChooser: Boolean = false,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cacheDir = progressStore.externalOpenCacheDir()
            val hash = MessageDigest.getInstance("SHA-256")
                .digest(url.toByteArray(Charsets.UTF_8))
                .take(8)
                .joinToString("") { "%02x".format(it) }
            val safeName = fileName.ifBlank { "brandy_file" }
                .replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_")
                .takeLast(96)
            val targetFile = File(cacheDir, "${hash}_$safeName")

            val reusable = targetFile.exists() && targetFile.length() > 0L &&
                (expectedSize <= 0L || targetFile.length() == expectedSize)
            if (!reusable) {
                val tmp = File(cacheDir, "${hash}_$safeName.part")
                try {
                    val req = Request.Builder().url(url).build()
                    http.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                        val body = resp.body ?: throw IOException("空响应体")
                        val total = body.contentLength().takeIf { it > 0L } ?: expectedSize
                        body.byteStream().use { input ->
                            tmp.outputStream().use { output ->
                                val buf = ByteArray(32 * 1024)
                                var readTotal = 0L
                                var lastEmit = 0L
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buf)
                                    if (n == -1) break
                                    output.write(buf, 0, n)
                                    readTotal += n
                                    val now = System.currentTimeMillis()
                                    if (now - lastEmit >= 80L) {
                                        lastEmit = now
                                        withContext(Dispatchers.Main) { onProgress(readTotal, total) }
                                    }
                                }
                                withContext(Dispatchers.Main) { onProgress(readTotal, total.coerceAtLeast(readTotal)) }
                            }
                        }
                    }
                    if (targetFile.exists()) targetFile.delete()
                    if (!tmp.renameTo(targetFile)) {
                        tmp.copyTo(targetFile, overwrite = true)
                        tmp.delete()
                    }
                    progressStore.trimCachesIfNeeded()
                } catch (e: CancellationException) {
                    tmp.delete()
                    throw e
                } catch (e: Exception) {
                    tmp.delete()
                    throw e
                }
            } else {
                targetFile.setLastModified(System.currentTimeMillis())
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                targetFile,
            )
            withContext(Dispatchers.Main) {
                openLocalUri(context, contentUri, fileName, forceChooser = forceChooser)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
