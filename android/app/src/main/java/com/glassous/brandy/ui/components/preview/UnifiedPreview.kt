package com.glassous.brandy.ui.components.preview

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.glassous.brandy.ui.components.DocumentPreview
import com.glassous.brandy.ui.components.PlayerPreview
import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.components.SuppressLiquidGlass
import com.glassous.brandy.ui.components.TEXT_PREVIEW_LIMIT
import com.glassous.brandy.ui.components.TopBarActionButton
import com.glassous.brandy.ui.components.TopBarActionCapsule
import com.glassous.brandy.ui.components.ZoomBox
import com.glassous.brandy.ui.components.codeLanguageFor
import com.glassous.brandy.ui.components.markdown.MarkdownCodeBlock
import com.glassous.brandy.ui.components.markdown.MarkdownText
import com.glassous.brandy.ui.components.previewType
import com.glassous.brandy.ui.components.readTextPreview
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.topbar.PageBackdropBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val UNIFIED_PDF_LIMIT = 32 * 1024 * 1024
private class UnifiedPdfTooLarge : IOException()

internal sealed interface UnifiedPreviewSource {
    data class Remote(val url: String, val http: OkHttpClient) : UnifiedPreviewSource
    data class LocalUri(val uri: Uri) : UnifiedPreviewSource
}

internal fun copyPreviewPdfBytes(input: InputStream, output: OutputStream) {
    val buffer = ByteArray(32 * 1024)
    var total = 0
    while (true) {
        val n = input.read(buffer)
        if (n == -1) break
        total += n
        if (total > UNIFIED_PDF_LIMIT) throw UnifiedPdfTooLarge()
        output.write(buffer, 0, n)
    }
}

internal fun parseDelimitedTable(text: String, delimiter: Char): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    val currentRow = mutableListOf<String>()
    val cell = StringBuilder()
    var inQuotes = false
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    var i = 0
    while (i < normalized.length) {
        val ch = normalized[i]
        when {
            ch == '"' -> {
                if (inQuotes && i + 1 < normalized.length && normalized[i + 1] == '"') {
                    cell.append('"')
                    i += 2
                    continue
                }
                inQuotes = !inQuotes
            }
            ch == delimiter && !inQuotes -> {
                currentRow.add(cell.toString().trim())
                cell.setLength(0)
            }
            ch == '\n' && !inQuotes -> {
                currentRow.add(cell.toString().trim())
                cell.setLength(0)
                if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow.toList())
                currentRow.clear()
            }
            else -> cell.append(ch)
        }
        i++
    }
    if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
        currentRow.add(cell.toString().trim())
        if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow.toList())
    }
    return rows
}

internal fun prettyPrintJson(raw: String): String {
    val trimmed = raw.trim()
    return runCatching {
        when {
            trimmed.startsWith('{') -> JSONObject(trimmed).toString(2)
            trimmed.startsWith('[') -> JSONArray(trimmed).toString(2)
            else -> raw
        }
    }.getOrDefault(raw)
}

internal fun previewGlyphFor(name: String): ImageVector = when (previewType(name)) {
    PreviewType.Image, PreviewType.Svg -> BrandyIcons.Image
    PreviewType.Video -> BrandyIcons.Video
    PreviewType.Audio -> BrandyIcons.Audio
    PreviewType.Pdf -> BrandyIcons.Pdf
    PreviewType.Html, PreviewType.Markdown, PreviewType.Csv, PreviewType.Code, PreviewType.Text -> BrandyIcons.FileText
    PreviewType.Other -> BrandyIcons.File
}

private suspend fun <T> OkHttpClient.readRemote(request: Request, read: (InputStream) -> T): T =
    suspendCancellableCoroutine { continuation ->
        val call = newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                try {
                    val value = response.use {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        read(checkNotNull(it.body).byteStream())
                    }
                    continuation.resume(value)
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                }
            }
        })
    }

/**
 * Shared full-bleed immersive preview chrome used identically by Chat, Cloud Drive, and Transfer previews:
 * no filename in top bar, no n/m file count, only top-left glass back button and top-right glass capsule.
 */
@Composable
internal fun UnifiedPreviewStage(
    backgroundColor: Color,
    onBack: () -> Unit,
    topBarModifier: Modifier = Modifier,
    capsuleActions: @Composable RowScope.() -> Unit,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    PageBackdropBox(
        modifier = Modifier.fillMaxSize().background(backgroundColor),
        backgroundColor = backgroundColor,
        topBar = {
            Row(
                modifier = topBarModifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TopBarActionButton(onClick = onBack) {
                    Icon(BrandyIcons.ArrowBack, contentDescription = "返回", modifier = Modifier.size(20.dp))
                }
                TopBarActionCapsule {
                    capsuleActions()
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            content()
            overlay()
        }
    }
}

private const val MAX_CSV_PREVIEW_ROWS = 300

private fun Painter.ratioOrNull(): Float? {
    val s = intrinsicSize
    return if (s.isSpecified && s.width > 0f && s.height > 0f) s.width / s.height else null
}

@Composable
internal fun UnifiedFilePreview(
    name: String,
    size: Long,
    source: UnifiedPreviewSource,
    onClose: () -> Unit,
    detail: String = "",
    onPrimaryAction: (() -> Unit)? = null,
    primaryActionLabel: String = "下载文件",
    primaryActionIcon: ImageVector = BrandyIcons.Download,
    isActive: Boolean = true,
    moving: Boolean = false,
    travelModifier: Modifier = Modifier,
    poster: Painter? = null,
) {
    val type = previewType(name)
    val ext = name.substringAfterLast('.', "").lowercase()
    val context = LocalContext.current
    val validSource = when (source) {
        is UnifiedPreviewSource.Remote -> source.url.toHttpUrlOrNull() != null
        is UnifiedPreviewSource.LocalUri -> source.uri.scheme == "content" || source.uri.scheme == "file"
    }
    val unavailable = when {
        !validSource -> "文件地址不可用"
        type == PreviewType.Other -> "暂不支持在线预览此格式"
        type == PreviewType.Pdf && size > UNIFIED_PDF_LIMIT -> "超过 32 MB 的 PDF 请下载后查看"
        else -> null
    }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var attempt by remember(name, source) { mutableIntStateOf(0) }

    key(name, source, type, attempt) {
        var error by remember { mutableStateOf(unavailable) }
        val fail = { error = "预览失败，请重试或使用其他方式打开" }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (error != null) {
                UnsupportedFileCard(
                    name = name,
                    size = size,
                    detail = detail,
                    message = error.orEmpty(),
                    showRetry = unavailable == null,
                    onRetry = { attempt++ },
                    primaryAction = if (validSource && onPrimaryAction != null) onPrimaryAction else null,
                    primaryActionLabel = primaryActionLabel,
                    primaryActionIcon = primaryActionIcon,
                    travelModifier = travelModifier,
                )
            } else when (type) {
                PreviewType.Image -> {
                    val model: Any = when (source) {
                        is UnifiedPreviewSource.Remote -> source.url
                        is UnifiedPreviewSource.LocalUri -> source.uri
                    }
                    val posterRatio = poster?.ratioOrNull()
                    var loading by remember { mutableStateOf(poster == null) }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ZoomBox(Modifier.fillMaxSize(), onTap = onClose) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                // Match the thumbnail's aspect ratio so shared-element transitions never stretch or snap.
                                val frame = if (posterRatio != null) {
                                    travelModifier.aspectRatio(posterRatio)
                                } else {
                                    travelModifier.fillMaxSize()
                                }
                                Box(frame) {
                                    AsyncImage(
                                        model = model,
                                        contentDescription = name,
                                        contentScale = if (posterRatio != null) ContentScale.Crop else ContentScale.Fit,
                                        placeholder = poster,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer { alpha = if (moving && poster != null) 0f else 1f },
                                        onSuccess = { loading = false },
                                        onError = { fail() },
                                    )
                                    if (moving && poster != null) {
                                        Image(poster, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    }
                                }
                            }
                        }
                        if (loading && !moving) {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }
                }
                PreviewType.Video -> {
                    val uri = when (source) {
                        is UnifiedPreviewSource.Remote -> Uri.parse(source.url)
                        is UnifiedPreviewSource.LocalUri -> source.uri
                    }
                    val posterRatio = poster?.ratioOrNull()
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (poster != null) {
                            val posterModifier = if (posterRatio != null) {
                                travelModifier.aspectRatio(posterRatio)
                            } else {
                                travelModifier.fillMaxSize()
                            }
                            Image(
                                poster,
                                contentDescription = name,
                                contentScale = if (posterRatio != null) ContentScale.Crop else ContentScale.Fit,
                                modifier = posterModifier,
                            )
                        }
                        if (isActive && !moving) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                PlayerPreview(
                                    uri = uri,
                                    video = true,
                                    fail = fail,
                                    fullScreen = true,
                                    controlsModifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
                PreviewType.Audio -> {
                    val uri = when (source) {
                        is UnifiedPreviewSource.Remote -> Uri.parse(source.url)
                        is UnifiedPreviewSource.LocalUri -> source.uri
                    }
                    Column(
                        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (isActive && !moving) {
                            PlayerPreview(
                                uri = uri,
                                video = false,
                                fail = fail,
                                fullScreen = true,
                                formatBadge = ext,
                                controlsModifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            )
                        }
                    }
                }
                PreviewType.Pdf -> {
                    var documentUri by remember {
                        mutableStateOf(if (source is UnifiedPreviewSource.LocalUri) source.uri else null)
                    }
                    if (source is UnifiedPreviewSource.Remote) {
                        val cache = context.cacheDir
                        LaunchedEffect(source.url) {
                            var temp: File? = null
                            try {
                                val request = Request.Builder().url(source.url).build()
                                withContext(Dispatchers.IO) {
                                    val file = File.createTempFile("preview-", ".pdf", cache)
                                    temp = file
                                    file.outputStream().use { out ->
                                        source.http.readRemote(request) { input -> copyPreviewPdfBytes(input, out) }
                                    }
                                    documentUri = Uri.fromFile(file)
                                }
                                awaitCancellation()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: UnifiedPdfTooLarge) {
                                error = "超过 32 MB 的 PDF 请下载后查看"
                            } catch (_: Exception) {
                                fail()
                            } finally {
                                temp?.delete()
                            }
                        }
                    }
                    val readyUri = documentUri
                    if (readyUri != null) {
                        DocumentPreview(
                            uri = readyUri,
                            fail = fail,
                            pageModifier = Modifier.fillMaxSize(),
                            immersive = true,
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
                PreviewType.Svg, PreviewType.Html, PreviewType.Markdown, PreviewType.Csv, PreviewType.Code, PreviewType.Text -> {
                    var text by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(source) {
                        try {
                            text = when (source) {
                                is UnifiedPreviewSource.Remote -> {
                                    val request = Request.Builder()
                                        .url(source.url)
                                        .header("Range", "bytes=0-$TEXT_PREVIEW_LIMIT")
                                        .build()
                                    source.http.readRemote(request, ::readTextPreview)
                                }
                                is UnifiedPreviewSource.LocalUri -> withContext(Dispatchers.IO) {
                                    checkNotNull(context.contentResolver.openInputStream(source.uri)).use(::readTextPreview)
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            fail()
                        }
                    }
                    val loaded = text
                    if (loaded == null) {
                        CircularProgressIndicator()
                    } else {
                        TextFormatViewer(
                            name = name,
                            ext = ext,
                            type = type,
                            rawText = loaded,
                            topPadding = statusTop + 62.dp,
                            bottomPadding = navBottom + 24.dp,
                            isActive = isActive,
                        )
                    }
                }
                PreviewType.Other -> Unit
            }
        }
    }
}

@Composable
private fun TextFormatViewer(
    name: String,
    ext: String,
    type: PreviewType,
    rawText: String,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    isActive: Boolean,
) {
    val isJson = ext == "json"
    val supportsToggle = type == PreviewType.Html || type == PreviewType.Svg ||
        type == PreviewType.Markdown || type == PreviewType.Csv || isJson
    var showSource by rememberSaveable(name, type) { mutableStateOf(false) }

    // Temporarily disable ALL liquid glass effects app-wide while rendering an HTML/SVG WebView
    // so the Backdrop GPU recording never flashes against WebView surfaces.
    val webViewActive = isActive && !showSource && (type == PreviewType.Html || type == PreviewType.Svg)
    SuppressLiquidGlass(active = webViewActive)

    val extraBottom = if (supportsToggle) 56.dp else 0.dp
    val scrollPadding = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(
            start = 16.dp,
            end = 16.dp,
            top = topPadding,
            bottom = bottomPadding + extraBottom,
        )

    Box(Modifier.fillMaxSize()) {
        when {
            showSource -> {
                val lang = codeLanguageFor(name)
                Box(scrollPadding) {
                    MarkdownCodeBlock(code = rawText, language = lang.ifBlank { "text" }, compact = false)
                }
            }
            type == PreviewType.Html -> SandboxedWebPreview(
                html = rawText,
                isSvg = false,
                topInsetPx = 0,
                modifier = Modifier.fillMaxSize().padding(top = topPadding - 6.dp),
            )
            type == PreviewType.Svg -> SandboxedWebPreview(
                html = rawText,
                isSvg = true,
                topInsetPx = 0,
                modifier = Modifier.fillMaxSize().padding(top = topPadding - 6.dp),
            )
            type == PreviewType.Markdown -> SelectionContainer {
                MarkdownText(text = rawText, modifier = scrollPadding, compact = false)
            }
            type == PreviewType.Csv -> {
                val delimiter = if (ext == "tsv") '\t' else ','
                val rows = remember(rawText, delimiter) { parseDelimitedTable(rawText, delimiter) }
                Box(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = topPadding, bottom = bottomPadding + extraBottom, start = 12.dp, end = 12.dp),
                ) {
                    CsvTableView(rows)
                }
            }
            type == PreviewType.Code -> {
                val content = remember(rawText, isJson) { if (isJson) prettyPrintJson(rawText) else rawText }
                Box(scrollPadding) {
                    MarkdownCodeBlock(code = content, language = codeLanguageFor(name), compact = false)
                }
            }
            else -> SelectionContainer {
                Text(
                    text = rawText,
                    modifier = scrollPadding,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }

        if (supportsToggle) {
            val renderedLabel = when {
                type == PreviewType.Csv -> "表格"
                type == PreviewType.Markdown -> "渲染"
                isJson -> "格式化"
                else -> "预览"
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (webViewActive) 0.96f else 0.90f),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TogglePill(label = renderedLabel, selected = !showSource) { showSource = false }
                    TogglePill(label = "源码", selected = showSource) { showSource = true }
                }
            }
        }
    }
}

@Composable
private fun TogglePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun SandboxedWebPreview(
    html: String,
    isSvg: Boolean,
    topInsetPx: Int,
    modifier: Modifier = Modifier,
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.5f
    val wrappedHtml = remember(html, isSvg, isDark) {
        if (isSvg) {
            val bgHex = if (isDark) "#121316" else "#FAFAFC"
            """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes">
                  <style>
                    html, body { margin: 0; padding: 16px; box-sizing: border-box; background: $bgHex; min-height: 100%; display: flex; align-items: center; justify-content: center; }
                    svg { max-width: 100%; height: auto; }
                  </style>
                </head>
                <body>$html</body>
                </html>
            """.trimIndent()
        } else {
            html
        }
    }

    AndroidView(
        modifier = modifier.background(bgColor),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    domStorageEnabled = false
                    builtInZoomControls = true
                    displayZoomControls = false
                    loadWithOverviewMode = true
                    useWideViewPort = !isSvg
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        return request?.url?.scheme != "about"
                    }
                }
            }
        },
        update = { webView ->
            val currentTag = webView.tag as? String
            if (currentTag != wrappedHtml) {
                webView.tag = wrappedHtml
                webView.setBackgroundColor(
                    if (bgColor.isSpecified) android.graphics.Color.argb(
                        (bgColor.alpha * 255).toInt(),
                        (bgColor.red * 255).toInt(),
                        (bgColor.green * 255).toInt(),
                        (bgColor.blue * 255).toInt(),
                    ) else android.graphics.Color.WHITE,
                )
                webView.loadDataWithBaseURL(null, wrappedHtml, "text/html", "UTF-8", null)
            }
            if (topInsetPx > 0) webView.setPadding(0, topInsetPx, 0, 0)
        },
    )
}

@Composable
private fun UnsupportedFileCard(
    name: String,
    size: Long,
    detail: String,
    message: String,
    showRetry: Boolean,
    onRetry: () -> Unit,
    primaryAction: (() -> Unit)?,
    primaryActionLabel: String,
    primaryActionIcon: ImageVector,
    travelModifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val extLabel = name.substringAfterLast('.', "").takeIf { it.isNotBlank() && it != name }?.uppercase() ?: "未知格式"
    val metaText = detail.ifBlank {
        listOf(extLabel, formatFileSize(size)).filter { it.isNotBlank() }.joinToString(" · ")
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = colors.primaryContainer,
            modifier = travelModifier.size(88.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    previewGlyphFor(name),
                    contentDescription = null,
                    modifier = Modifier.size(42.dp),
                    tint = colors.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = name.ifBlank { "未命名文件" },
            style = MaterialTheme.typography.titleLarge,
            color = colors.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = extLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier
                    .background(colors.primaryContainer.copy(alpha = 0.65f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            if (metaText != extLabel) {
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showRetry) {
                TextButton(onClick = onRetry) { Text("重试") }
            }
            if (primaryAction != null) {
                Button(onClick = primaryAction) {
                    Icon(primaryActionIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(primaryActionLabel)
                }
            }
        }
    }
}

private class CsvTableMetrics {
    var colWidths: IntArray = IntArray(0)
    var rowHeights: IntArray = IntArray(0)
}

@Composable
private fun CsvTableView(rows: List<List<String>>) {
    if (rows.isEmpty()) {
        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            Text("空表格文件", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val borderColor = colors.outlineVariant.copy(alpha = if (isDark) 0.42f else 0.6f)
    val headerBg = colors.surfaceContainerHigh
    val zebraBg = colors.onSurface.copy(alpha = 0.04f)
    val truncated = rows.size > MAX_CSV_PREVIEW_ROWS
    val visibleRows = remember(rows) { rows.take(MAX_CSV_PREVIEW_ROWS) }
    val colCount = visibleRows.maxOf { it.size }
    val normalized = remember(visibleRows, colCount) {
        visibleRows.map { row -> List(colCount) { idx -> row.getOrElse(idx) { "" } } }
    }
    val metrics = remember(normalized) { CsvTableMetrics() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
                .horizontalScroll(rememberScrollState()),
        ) {
            Layout(
                modifier = Modifier.drawBehind {
                    val cw = metrics.colWidths
                    val rh = metrics.rowHeights
                    if (cw.isEmpty() || rh.isEmpty()) return@drawBehind
                    val totalW = size.width
                    var y = 0f
                    for (r in rh.indices) {
                        val h = rh[r].toFloat()
                        when {
                            r == 0 -> drawRect(headerBg, Offset(0f, y), Size(totalW, h))
                            r % 2 == 0 -> drawRect(zebraBg, Offset(0f, y), Size(totalW, h))
                        }
                        if (r > 0) {
                            drawLine(borderColor, Offset(0f, y), Offset(totalW, y), 0.75.dp.toPx())
                        }
                        y += h
                    }
                    var x = 0f
                    for (c in cw.indices) {
                        if (c > 0) {
                            drawLine(borderColor.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, size.height), 0.5.dp.toPx())
                        }
                        x += cw[c].toFloat()
                    }
                },
                content = {
                    normalized.forEachIndexed { r, row ->
                        val isHeader = r == 0
                        row.forEach { value ->
                            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isHeader) colors.onSurface else colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
            ) { measurables, _ ->
                if (colCount == 0 || normalized.isEmpty()) return@Layout layout(0, 0) {}
                val rowCount = normalized.size
                val colWidths = IntArray(colCount)
                val maxCellWidth = 260.dp.roundToPx()
                val loose = Constraints(minWidth = 0, maxWidth = maxCellWidth, minHeight = 0, maxHeight = Constraints.Infinity)
                val placeables = Array(rowCount) { r ->
                    Array(colCount) { c ->
                        val p = measurables[r * colCount + c].measure(loose)
                        colWidths[c] = maxOf(colWidths[c], p.width)
                        p
                    }
                }
                val rowHeights = IntArray(rowCount) { r -> placeables[r].maxOf { it.height } }
                metrics.colWidths = colWidths
                metrics.rowHeights = rowHeights
                layout(colWidths.sum(), rowHeights.sum()) {
                    var y = 0
                    for (r in 0 until rowCount) {
                        var x = 0
                        for (c in 0 until colCount) {
                            val p = placeables[r][c]
                            val dy = (rowHeights[r] - p.height) / 2
                            p.placeRelative(x, y + dy)
                            x += colWidths[c]
                        }
                        y += rowHeights[r]
                    }
                }
            }
        }
        if (truncated) {
            Text(
                text = "仅预览前 $MAX_CSV_PREVIEW_ROWS 行（共 ${rows.size} 行），可下载或切换源码查看完整内容",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
