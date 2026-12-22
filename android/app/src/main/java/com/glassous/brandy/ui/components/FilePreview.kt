package com.glassous.brandy.ui.components

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.glassous.brandy.ui.icons.BrandyIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

enum class PreviewType {
    Image,
    Svg,
    Audio,
    Video,
    Pdf,
    Docx,
    Xlsx,
    Pptx,
    Epub,
    Archive,
    Font,
    Calendar,
    Contact,
    Lyrics,
    Html,
    Markdown,
    Csv,
    Code,
    Text,
    Other;

    val isVisualMedia: Boolean
        get() = this == Image || this == Video

    val isMedia: Boolean
        get() = this == Audio || this == Video

    val isTextLike: Boolean
        get() = this == Svg || this == Html || this == Markdown || this == Csv ||
            this == Code || this == Text || this == Calendar || this == Contact || this == Lyrics

    /** Maps granular preview types back to the 6 broad filter categories used in transfer history. */
    fun historyCategory(): PreviewType = when (this) {
        Svg -> Image
        Docx, Xlsx, Pptx, Epub -> Pdf
        Html, Markdown, Csv, Code, Text, Calendar, Contact, Lyrics -> Text
        Archive, Font -> Other
        else -> this
    }
}

private val KNOWN_TEXT_FILENAMES = setOf(
    "readme", "license", "notice", "changelog", "dockerfile", "makefile",
    ".gitignore", ".gitattributes", ".editorconfig", ".env", "gemfile", "podfile", "procfile",
)

internal fun previewType(name: String): PreviewType {
    val fileName = name.substringAfterLast('/').substringAfterLast('\\')
    val lowerName = fileName.lowercase()
    if (lowerName in KNOWN_TEXT_FILENAMES) return PreviewType.Text
    return when (lowerName.substringAfterLast('.', "")) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "avif", "heic", "heif", "ico", "tif", "tiff", "dng" -> PreviewType.Image
        "svg" -> PreviewType.Svg
        "mp3", "wav", "m4a", "aac", "flac", "ogg", "opus", "amr", "wma",
        "alac", "aiff", "aif", "ape", "mka", "oga", "spx", "ac3", "eac3",
        "dts", "mp2", "mid", "midi", "caf", "wv", "tta", "m4b", "m4r", "3ga" -> PreviewType.Audio
        "mp4", "webm", "mov", "m4v", "mkv", "3gp", "avi",
        "ts", "m2ts", "mts", "flv", "f4v", "ogv", "m3u8", "mpd", "wmv", "asf", "mpg", "mpeg", "vob" -> PreviewType.Video
        "pdf" -> PreviewType.Pdf
        "docx" -> PreviewType.Docx
        "xlsx" -> PreviewType.Xlsx
        "pptx" -> PreviewType.Pptx
        "epub" -> PreviewType.Epub
        "zip", "jar", "apk", "aab", "cbz", "tar", "gz", "tgz" -> PreviewType.Archive
        "ttf", "otf", "ttc" -> PreviewType.Font
        "ics" -> PreviewType.Calendar
        "vcf" -> PreviewType.Contact
        "lrc", "srt", "vtt" -> PreviewType.Lyrics
        "html", "htm" -> PreviewType.Html
        "md", "markdown" -> PreviewType.Markdown
        "csv", "tsv" -> PreviewType.Csv
        "json", "jsonl", "json5", "jsonc", "ndjson", "xml", "yaml", "yml", "toml", "sql",
        "kt", "kts", "java", "js", "jsx", "mjs", "cjs", "ts", "tsx",
        "py", "go", "rs", "c", "h", "cpp", "cc", "cxx", "hpp", "cs",
        "swift", "php", "rb", "sh", "bash", "zsh", "ps1", "bat", "cmd",
        "css", "scss", "less", "gradle", "vue", "svelte", "diff", "patch", "tex", "bib",
        "graphql", "gql", "proto", "prisma", "tf", "hcl", "lua", "dart", "scala",
        "groovy", "zig", "nim", "ex", "exs", "erl", "clj", "hs", "ml", "pl", "cmake", "nix" -> PreviewType.Code
        "txt", "log", "ini", "conf", "cfg", "env", "properties", "ass", "ssa", "nfo", "reg",
        "editorconfig", "gitignore", "makefile", "dockerfile", "lock", "readme", "license" -> PreviewType.Text
        else -> PreviewType.Other
    }
}

internal fun codeLanguageFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "htm" -> "html"
    "kts", "gradle" -> "kotlin"
    "mjs", "cjs", "jsx" -> "js"
    "tsx" -> "ts"
    "jsonl" -> "json"
    "yml" -> "yaml"
    "cc", "cxx", "hpp" -> "cpp"
    "zsh" -> "sh"
    "bash" -> "sh"
    "svg" -> "xml"
    else -> name.substringAfterLast('.', "").lowercase()
}

@Composable
internal fun ZoomBox(
    modifier: Modifier = Modifier.fillMaxWidth().height(360.dp),
    onTap: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }

    fun applyZoom(center: Offset, zoom: Float, movement: Offset) {
        val previous = scale
        val next = (previous * zoom).coerceIn(1f, 5f)
        val maxX = bounds.width * (next - 1f) / 2f
        val maxY = bounds.height * (next - 1f) / 2f
        val pivot = if (center.isSpecified) center - bounds.toSize().center else Offset.Zero
        val shifted = pivot + (pan - pivot) * (next / previous) + movement
        scale = next
        pan = if (next <= 1.001f) Offset.Zero else Offset(shifted.x.coerceIn(-maxX, maxX), shifted.y.coerceIn(-maxY, maxY))
    }

    val transformState = rememberTransformableState { center, zoom, movement, _ ->
        applyZoom(center, zoom, movement)
    }

    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { bounds = it }
            .pointerInput(onTap) {
                detectTapGestures(
                    onTap = if (onTap != null) { { onTap() } } else null,
                    onDoubleTap = { tap ->
                        applyZoom(tap, if (scale > 1.01f) 1f / scale else 2.2f, Offset.Zero)
                    },
                )
            }
            // Only consume single-finger drags when zoomed in so HorizontalPager can swipe freely at 1x.
            .transformable(state = transformState, canPan = { scale > 1.01f }),
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = pan.x
                translationY = pan.y
            },
        ) { content() }
    }
}

@Composable
internal fun DocumentPreview(
    uri: Uri,
    fail: () -> Unit,
    pageModifier: Modifier = Modifier.fillMaxWidth().height(360.dp),
    immersive: Boolean = false,
) {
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
                            val bitmap = Bitmap.createBitmap(
                                (page.width * scale).toInt().coerceAtLeast(1),
                                (page.height * scale).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888,
                            )
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap to pdf.pageCount
                        }
                    }
                }
            }
            image = result.first
            count = result.second
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            fail()
        }
    }
    if (immersive) {
        Box(pageModifier) {
            key(index) {
                ZoomBox(Modifier.fillMaxSize()) {
                    image?.let { Image(it.asImageBitmap(), "第 ${index + 1} 页", Modifier.fillMaxSize()) }
                }
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                    IconButton(onClick = { index-- }, enabled = index > 0) { Icon(BrandyIcons.ChevronLeft, "上一页") }
                    AnimatedContent(if (count > 0) "${index + 1} / $count" else "读取中", label = "pdfPage") { Text(it) }
                    IconButton(onClick = { index++ }, enabled = index + 1 < count) { Icon(BrandyIcons.ChevronRight, "下一页") }
                }
            }
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { index-- }, enabled = index > 0) { Icon(BrandyIcons.ChevronLeft, "上一页") }
            AnimatedContent(if (count > 0) "${index + 1} / $count" else "读取中", label = "pdfPage") { Text(it) }
            IconButton(onClick = { index++ }, enabled = index + 1 < count) { Icon(BrandyIcons.ChevronRight, "下一页") }
        }
        key(index) {
            ZoomBox(pageModifier) {
                image?.let { Image(it.asImageBitmap(), "第 ${index + 1} 页", Modifier.fillMaxSize()) }
            }
        }
    }
}

internal const val TEXT_PREVIEW_LIMIT = 512 * 1024

internal fun readTextPreview(input: InputStream): String {
    val bytes = input.readNBytes(TEXT_PREVIEW_LIMIT + 1)
    val truncated = bytes.size > TEXT_PREVIEW_LIMIT
    val text = bytes.decodeToString(0, minOf(bytes.size, TEXT_PREVIEW_LIMIT)).removePrefix("\uFEFF")
    return text.ifEmpty { "空文件" } + if (truncated) "\n… 仅展示前 512 KiB" else ""
}
