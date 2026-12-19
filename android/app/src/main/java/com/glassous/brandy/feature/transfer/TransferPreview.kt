package com.glassous.brandy.feature.transfer

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.glassous.brandy.ui.formatFileSize
import com.glassous.glescompose.dialog.LiquidGlassDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal enum class PreviewType { Image, Audio, Video, Pdf, Text, Other }

internal fun TransferFile.previewType() = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg","jpeg","png","gif","webp","bmp","avif","heic","heif" -> PreviewType.Image
    "mp3","wav","m4a","aac","flac","ogg","opus" -> PreviewType.Audio
    "mp4","webm","mov","m4v","mkv","3gp" -> PreviewType.Video
    "pdf" -> PreviewType.Pdf
    "txt","log","csv","md","xml","json","yaml","yml","js","ts","css","html","kt","py","go","ini","srt" -> PreviewType.Text
    else -> PreviewType.Other
}

@Composable
internal fun TransferPreview(file: TransferFile, dismiss: () -> Unit) {
    val uri = remember(file) { Uri.parse(file.source) }
    LiquidGlassDialog(onDismissRequest = dismiss) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(formatFileSize(file.size), style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = dismiss, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Close, "关闭预览") }
        }
        key(file.source) {
            var failed by remember { mutableStateOf(uri.scheme != "content") }
            val fail = { failed = true }
            Column(Modifier.fillMaxWidth().padding(14.dp).heightIn(max = 480.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (failed) Text("文件已移动、权限已过期或格式不受支持。", Modifier.padding(20.dp))
                else when (file.previewType()) {
                    PreviewType.Image -> ZoomBox {
                        AsyncImage(model = uri, contentDescription = file.name, onError = { fail() }, modifier = Modifier.fillMaxSize())
                    }
                    PreviewType.Text -> TextPreview(uri, fail)
                    PreviewType.Pdf -> DocumentPreview(uri, fail)
                    PreviewType.Audio, PreviewType.Video -> PlayerPreview(uri, file.previewType() == PreviewType.Video, fail)
                    PreviewType.Other -> Text("暂不支持此格式的预览")
                }
            }
        }
    }
}

@Composable
private fun ZoomBox(content: @Composable () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxWidth().height(360.dp).clipToBounds().pointerInput(Unit) {
        detectTransformGestures { _, move, zoom, _ ->
            scale = (scale * zoom).coerceIn(1f, 5f)
            val w = size.width * (scale - 1) / 2
            val h = size.height * (scale - 1) / 2
            pan = Offset((pan.x + move.x).coerceIn(-w, w), (pan.y + move.y).coerceIn(-h, h))
        }
    }) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y
        }) { content() }
    }
}

@Composable
private fun TextPreview(uri: Uri, fail: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(uri) {
        try {
            text = withContext(Dispatchers.IO) {
                val limit = 256 * 1024
                val bytes = checkNotNull(resolver.openInputStream(uri)).use { it.readNBytes(limit + 1) }
                bytes.decodeToString(0, minOf(limit, bytes.size)).ifEmpty { "空文件" } +
                    if (bytes.size > limit) "\n… 仅展示前 256 KiB" else ""
            }
        } catch (_: Exception) { fail() }
    }
    if (text == null) CircularProgressIndicator()
    else SelectionContainer { Text(text.orEmpty(), Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) }
}

@Composable
private fun DocumentPreview(uri: Uri, fail: () -> Unit) {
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
        IconButton(onClick = { index-- }, enabled = index > 0) { Icon(Icons.Outlined.ChevronLeft, "上一页") }
        AnimatedContent(if (count > 0) "${index + 1} / $count" else "读取中", label = "pdfPage") { Text(it) }
        IconButton(onClick = { index++ }, enabled = index + 1 < count) { Icon(Icons.Outlined.ChevronRight, "下一页") }
    }
    key(index) { ZoomBox {
        image?.let { Image(it.asImageBitmap(), "第 ${index + 1} 页", Modifier.fillMaxSize()) }
    } }
}

@Composable
private fun PlayerPreview(uri: Uri, video: Boolean, fail: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(uri) { MediaPlayer() }
    var playing by remember { mutableStateOf(false) }
    var duration by remember { mutableIntStateOf(0) }
    var position by remember { mutableFloatStateOf(0f) }
    var ratio by remember { mutableFloatStateOf(16f / 9) }
    var texture by remember { mutableStateOf<TextureView?>(null) }
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && playing) { player.pause(); playing = false }
        }
        lifecycle.addObserver(observer)
        player.setOnPreparedListener { duration = it.duration.coerceAtLeast(1) }
        player.setOnVideoSizeChangedListener { _, w, h -> if (h > 0 && w > 0) ratio = w.toFloat() / h }
        player.setOnCompletionListener { playing = false; position = 0f; it.seekTo(0) }
        player.setOnErrorListener { _, _, _ -> fail(); true }
        try {
            checkNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r")).use { player.setDataSource(it) }
            player.prepareAsync()
        } catch (_: Exception) { fail() }
        onDispose {
            lifecycle.removeObserver(observer)
            texture?.surfaceTextureListener = null
            player.release()
        }
    }
    LaunchedEffect(playing) {
        while (playing) { position = player.currentPosition.toFloat(); delay(300) }
    }
    if (video) AndroidView(factory = { ctx ->
        TextureView(ctx).also { view ->
            texture = view
            view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
                    val surface = Surface(t)
                    try { player.setSurface(surface) } finally { surface.release() }
                }
                override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { player.setSurface(null); return true }
                override fun onSurfaceTextureUpdated(t: SurfaceTexture) = Unit
                override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = Unit
            }
        }
    }, modifier = Modifier.heightIn(max = 290.dp).aspectRatio(ratio))
    else Icon(Icons.Outlined.Headphones, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
    if (duration == 0) CircularProgressIndicator() else Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = {
            if (playing) player.pause() else player.start()
            playing = !playing
        }) { Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playing) "暂停" else "播放") }
        Slider(position.coerceIn(0f, duration.toFloat()), onValueChange = {
            position = it
            player.seekTo(it.toInt())
        }, modifier = Modifier.weight(1f), valueRange = 0f..duration.toFloat())
        val seconds = position.toInt() / 1000
        Text("%d:%02d".format(seconds / 60, seconds % 60), style = MaterialTheme.typography.labelMedium)
    }
}
