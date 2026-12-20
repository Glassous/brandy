package com.glassous.brandy.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.glassous.brandy.ui.icons.BrandyIcons
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class PreviewType { Image, Audio, Video, Pdf, Text, Other }

internal fun previewType(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg","jpeg","png","gif","webp","bmp","avif","heic","heif" -> PreviewType.Image
    "mp3","wav","m4a","aac","flac","ogg","opus","amr" -> PreviewType.Audio
    "mp4","webm","mov","m4v","mkv","3gp","avi" -> PreviewType.Video
    "pdf" -> PreviewType.Pdf
    "txt","log","csv","md","xml","json","yaml","yml","js","ts","css","html","kt","py","go","ini","srt" -> PreviewType.Text
    else -> PreviewType.Other
}

@Composable
internal fun ZoomBox(modifier: Modifier = Modifier.fillMaxWidth().height(360.dp), content: @Composable () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.clipToBounds()
        .pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { tap ->
                scale = if (scale > 1f) 1f else 2f
                pan = (Offset(size.width / 2f, size.height / 2f) - tap) * (scale - 1f)
            })
        }
        .pointerInput(Unit) {
            detectTransformGestures { center, move, zoom, _ ->
                val next = (scale * zoom).coerceIn(1f, 5f)
                val focus = center - Offset(size.width / 2f, size.height / 2f)
                val offset = focus + (pan - focus) * (next / scale) + move
                val w = size.width * (next - 1) / 2
                val h = size.height * (next - 1) / 2
                pan = Offset(offset.x.coerceIn(-w, w), offset.y.coerceIn(-h, h))
                scale = next
            }
        }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y
        }) { content() }
    }
}

@Composable
internal fun DocumentPreview(uri: Uri, fail: () -> Unit, pageModifier: Modifier = Modifier.fillMaxWidth().height(360.dp)) {
    val resolver = LocalContext.current.contentResolver
    var index by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri, index) {
        val pageIndex = index
        image = null
        try {
            val result = withContext(Dispatchers.IO) {
                checkNotNull(resolver.openFileDescriptor(uri, "r")).use { fd ->
                    PdfRenderer(fd).use { pdf ->
                        pdf.openPage(pageIndex).use { page ->
                            val scale = 1800f / maxOf(page.width, page.height)
                            val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                                (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap to pdf.pageCount
                        }
                    }
                }
            }
            image = result.first
            count = result.second
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { fail() }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { index-- }, enabled = index > 0) { Icon(BrandyIcons.ChevronLeft, "上一页") }
        AnimatedContent(if (count > 0) "${index + 1} / $count" else "读取中", label = "pdfPage") { Text(it) }
        IconButton(onClick = { index++ }, enabled = index + 1 < count) { Icon(BrandyIcons.ChevronRight, "下一页") }
    }
    key(index) { ZoomBox(pageModifier) {
        image?.let { Image(it.asImageBitmap(), "第 ${index + 1} 页", Modifier.fillMaxSize()) }
    } }
}

internal const val TEXT_PREVIEW_LIMIT = 256 * 1024

internal fun readTextPreview(input: InputStream): String {
    val bytes = input.readNBytes(TEXT_PREVIEW_LIMIT + 1)
    val truncated = bytes.size > TEXT_PREVIEW_LIMIT
    val text = bytes.decodeToString(0, minOf(bytes.size, TEXT_PREVIEW_LIMIT)).removePrefix("\uFEFF")
    return text.ifEmpty { "空文件" } + if (truncated) "\n… 仅展示前 256 KiB" else ""
}
