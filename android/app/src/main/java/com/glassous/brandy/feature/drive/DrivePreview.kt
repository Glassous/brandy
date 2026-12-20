package com.glassous.brandy.feature.drive

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import com.glassous.brandy.ui.icons.BrandyIcons
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val PDF_LIMIT = 32 * 1024 * 1024
private class PdfTooLarge : IOException()

internal fun copyPreviewPdf(input: InputStream, output: OutputStream) {
    val buffer = ByteArray(32 * 1024)
    var total = 0
    while (true) {
        val n = input.read(buffer)
        if (n == -1) break
        total += n
        if (total > PDF_LIMIT) throw PdfTooLarge()
        output.write(buffer, 0, n)
    }
}

// Read on OkHttp's worker. Closing the preview also cancels an in-flight body read.
private suspend fun <T> OkHttpClient.readPreview(request: Request, read: (InputStream) -> T): T =
    suspendCancellableCoroutine { continuation ->
        val call = newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                try {
                    val value = response.use {
                        if (!it.isSuccessful) throw IOException()
                        read(checkNotNull(it.body).byteStream())
                    }
                    continuation.resume(value)
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                }
            }
        })
    }

@Composable
internal fun DrivePreview(item: DiskItemDto, http: OkHttpClient, onDownload: () -> Unit) {
    val type = previewType(item.name)
    val validUrl = item.url.toHttpUrlOrNull() != null
    val unavailable = when {
        !validUrl -> "文件地址不可用"
        type == PreviewType.Other -> "暂不支持此格式的预览"
        type == PreviewType.Pdf && item.size > PDF_LIMIT -> "超过 32 MB 的 PDF 请下载后查看"
        else -> null
    }
    var attempt by remember { mutableIntStateOf(0) }
    key(item.url, type, attempt) {
        var error by remember { mutableStateOf(unavailable) }
        val fail = { error = "预览失败，请重试或下载后打开" }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (error != null) {
                Icon(driveIcon(item), null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                Text(error.orEmpty(), Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (unavailable == null) TextButton(onClick = { attempt++ }) { Text("重试") }
                    if (validUrl) FilledTonalButton(onClick = onDownload) {
                        Icon(BrandyIcons.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("下载文件")
                    }
                }
            } else when (type) {
                PreviewType.Image -> {
                    var loading by remember { mutableStateOf(true) }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ZoomBox(Modifier.fillMaxSize()) {
                            AsyncImage(item.url, item.name, Modifier.fillMaxSize(),
                                onSuccess = { loading = false }, onError = { fail() })
                        }
                        if (loading) CircularProgressIndicator()
                    }
                }
                PreviewType.Video, PreviewType.Audio ->
                    PlayerPreview(Uri.parse(item.url), type == PreviewType.Video, fail, fullScreen = true)
                PreviewType.Pdf, PreviewType.Text -> {
                    val cache = LocalContext.current.cacheDir
                    var document by remember { mutableStateOf<Uri?>(null) }
                    var text by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(item.url, type) {
                        var temp: File? = null
                        try {
                            val request = Request.Builder().url(item.url).apply {
                                if (type == PreviewType.Text) header("Range", "bytes=0-$TEXT_PREVIEW_LIMIT")
                            }.build()
                            if (type == PreviewType.Text) {
                                text = http.readPreview(request, ::readTextPreview)
                            } else {
                                withContext(Dispatchers.IO) {
                                    val file = File.createTempFile("drive-", ".pdf", cache)
                                    temp = file
                                    file.outputStream().use { out ->
                                        http.readPreview(request) { input -> copyPreviewPdf(input, out) }
                                    }
                                    document = Uri.fromFile(file)
                                }
                                awaitCancellation()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: PdfTooLarge) {
                            error = "超过 32 MB 的 PDF 请下载后查看"
                        } catch (_: Exception) {
                            fail()
                        } finally {
                            temp?.delete()
                        }
                    }
                    when {
                        document != null -> DocumentPreview(checkNotNull(document), fail, Modifier.weight(1f).fillMaxWidth())
                        text != null -> Surface(Modifier.fillMaxSize(), shape = MaterialTheme.shapes.large) {
                            SelectionContainer {
                                Text(text.orEmpty(), Modifier.verticalScroll(rememberScrollState()).padding(16.dp))
                            }
                        }
                        else -> CircularProgressIndicator()
                    }
                }
                PreviewType.Other -> Unit
            }
        }
    }
}
