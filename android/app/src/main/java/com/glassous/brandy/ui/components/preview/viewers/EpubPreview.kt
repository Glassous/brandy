package com.glassous.brandy.ui.components.preview.viewers

import android.util.Xml
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.glassous.brandy.ui.components.SuppressLiquidGlass
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipFile

internal data class EpubChapter(val title: String, val html: String)
internal data class EpubBook(val title: String, val chapters: List<EpubChapter>)

internal fun parseEpubBook(file: File): EpubBook {
    ZipFile(file).use { zip ->
        var opfPath = ""
        zip.getEntry("META-INF/container.xml")?.let { ze ->
            zip.getInputStream(ze).use { input ->
                val parser = Xml.newPullParser().apply {
                    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                    setInput(input, "UTF-8")
                }
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && parser.name.substringAfterLast(':') == "rootfile") {
                        opfPath = parser.getAttributeValue(null, "full-path").orEmpty()
                        if (opfPath.isNotBlank()) break
                    }
                    ev = parser.next()
                }
            }
        }
        if (opfPath.isBlank()) {
            opfPath = zip.entries().asSequence().firstOrNull { it.name.endsWith(".opf", true) }?.name.orEmpty()
        }
        val opfDir = opfPath.substringBeforeLast('/', "").let { if (it.isBlank()) "" else "$it/" }
        val manifest = mutableMapOf<String, String>()
        val spine = mutableListOf<String>()
        var bookTitle = file.nameWithoutExtension

        zip.getEntry(opfPath)?.let { ze ->
            zip.getInputStream(ze).use { input ->
                val parser = Xml.newPullParser().apply {
                    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                    setInput(input, "UTF-8")
                }
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        when (parser.name.substringAfterLast(':')) {
                            "title" -> bookTitle = parser.nextText().ifBlank { bookTitle }
                            "item" -> {
                                val id = parser.getAttributeValue(null, "id").orEmpty()
                                val href = parser.getAttributeValue(null, "href").orEmpty()
                                if (id.isNotBlank() && href.isNotBlank()) manifest[id] = href
                            }
                            "itemref" -> {
                                val idref = parser.getAttributeValue(null, "idref").orEmpty()
                                if (idref.isNotBlank()) spine.add(idref)
                            }
                        }
                    }
                    ev = parser.next()
                }
            }
        }

        val chapters = spine.mapIndexedNotNull { idx, idref ->
            val href = manifest[idref] ?: return@mapIndexedNotNull null
            val entryPath = "$opfDir$href".replace("//", "/")
            val ze = zip.getEntry(entryPath) ?: return@mapIndexedNotNull null
            val rawHtml = zip.getInputStream(ze).bufferedReader().use { it.readText() }
            val titleMatch = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(rawHtml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            EpubChapter(
                title = titleMatch.ifBlank { "第 ${idx + 1} 章" },
                html = rawHtml,
            )
        }
        return EpubBook(bookTitle, chapters)
    }
}

@Composable
internal fun EpubPreviewViewer(
    file: File,
    initialChapter: Int = 0,
    onChapterChanged: (Int) -> Unit = {},
    topPadding: Dp,
    bottomPadding: Dp,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    SuppressLiquidGlass(active = isActive)
    var book by remember(file) { mutableStateOf<EpubBook?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    var chapterIndex by remember(file) { mutableIntStateOf(initialChapter) }
    var showToc by remember { mutableStateOf(false) }

    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            runCatching { parseEpubBook(file) }
                .onSuccess { book = it }
                .onFailure { error = "EPUB 解析失败：${it.message ?: "文件损坏"}" }
        }
    }

    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f

    when {
        error != null -> Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(error.orEmpty(), color = colors.error)
        }
        book == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        book!!.chapters.isEmpty() -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("电子书未找到可读章节", color = colors.onSurfaceVariant)
        }
        else -> {
            val loaded = book!!
            val safeIdx = chapterIndex.coerceIn(0, loaded.chapters.lastIndex)
            LaunchedEffect(safeIdx) { onChapterChanged(safeIdx) }
            val chapter = loaded.chapters[safeIdx]
            val styledHtml = remember(chapter.html, isDark) {
                val bg = if (isDark) "#111319" else "#FAF8F3"
                val fg = if (isDark) "#E4E6EE" else "#23252C"
                """
                <!DOCTYPE html>
                <html><head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                  body { background: $bg; color: $fg; font-size: 16px; line-height: 1.75; padding: 18px 20px 88px 20px; margin: 0; word-wrap: break-word; }
                  img { max-width: 100%; height: auto; border-radius: 8px; }
                  a { color: #5C7CFA; text-decoration: none; }
                </style>
                </head><body>${chapter.html}</body></html>
                """.trimIndent()
            }

            Box(modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize().padding(top = topPadding - 6.dp).background(colors.background),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true
                            }
                        }
                    },
                    update = { wv ->
                        if (wv.tag != styledHtml) {
                            wv.tag = styledHtml
                            wv.loadDataWithBaseURL(null, styledHtml, "text/html", "UTF-8", null)
                        }
                    },
                )

                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.94f),
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { if (safeIdx > 0) chapterIndex = safeIdx - 1 }, enabled = safeIdx > 0) {
                            Icon(BrandyIcons.ChevronLeft, "上一章", modifier = Modifier.size(20.dp))
                        }
                        Text(
                            text = "${safeIdx + 1} / ${loaded.chapters.size}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { showToc = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { if (safeIdx < loaded.chapters.lastIndex) chapterIndex = safeIdx + 1 }, enabled = safeIdx < loaded.chapters.lastIndex) {
                            Icon(BrandyIcons.ChevronRight, "下一章", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            if (showToc) {
                FloatingBottomSheet(
                    onDismissRequest = { showToc = false },
                    sheetState = rememberFloatingBottomSheetState(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = handleTopInset, bottom = 16.dp)) {
                        Text(loaded.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(14.dp))
                        LazyColumn(Modifier.fillMaxWidth().height(340.dp)) {
                            itemsIndexed(loaded.chapters) { idx, ch ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable {
                                            chapterIndex = idx
                                            showToc = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = ch.title,
                                        color = if (idx == safeIdx) colors.primary else colors.onSurface,
                                        fontWeight = if (idx == safeIdx) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
