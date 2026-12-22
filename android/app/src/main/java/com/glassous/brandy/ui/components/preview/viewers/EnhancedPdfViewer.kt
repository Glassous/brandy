package com.glassous.brandy.ui.components.preview.viewers

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.brandy.ui.components.ZoomBox
import com.glassous.brandy.ui.icons.BrandyIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 升级版 PDF 阅读器：
 * - 支持「连续竖向滑动」与「单页精读（双指缩放）」一键切换
 * - 内置 LRU 位图缓存池（避免长 PDF OOM），线程安全互斥渲染
 * - 底部 M3E 悬浮页码与快速跳页滑块，自动记忆上次阅读页码
 */
@Composable
internal fun EnhancedPdfViewer(
    uri: Uri,
    initialPage: Int = 0,
    onPageChanged: (Int) -> Unit = {},
    fail: () -> Unit,
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mutex = remember(uri) { Mutex() }
    val bitmapCache = remember(uri) {
        object : LruCache<Int, Bitmap>(6) {
            override fun entryRemoved(evicted: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
                // 不主动 recycle 避免正在 Compose 绘制中的位图异常
            }
        }
    }

    var pageCount by remember(uri) { mutableIntStateOf(0) }
    var continuousMode by remember { mutableStateOf(true) }
    var singlePageIndex by remember(uri) { mutableIntStateOf(initialPage.coerceAtLeast(0)) }
    var showJumpSlider by remember { mutableStateOf(false) }

    var rendererHolder by remember(uri) { mutableStateOf<Pair<android.os.ParcelFileDescriptor, PdfRenderer>?>(null) }

    DisposableEffect(uri) {
        onDispose {
            rendererHolder?.let { (fd, renderer) ->
                runCatching { renderer.close() }
                runCatching { fd.close() }
            }
            rendererHolder = null
        }
    }

    LaunchedEffect(uri) {
        withContext(Dispatchers.IO) {
            runCatching {
                val fd = checkNotNull(context.contentResolver.openFileDescriptor(uri, "r"))
                val pdf = PdfRenderer(fd)
                rendererHolder = fd to pdf
                pageCount = pdf.pageCount
            }.onFailure {
                withContext(Dispatchers.Main) { fail() }
            }
        }
    }

    suspend fun renderPage(index: Int, targetMaxPx: Int = 1600): Bitmap? {
        bitmapCache.get(index)?.let { return it }
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                bitmapCache.get(index)?.let { return@withLock it }
                val pdf = rendererHolder?.second ?: return@withLock null
                if (index !in 0 until pdf.pageCount) return@withLock null
                pdf.openPage(index).use { page ->
                    val scale = targetMaxPx.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmapCache.put(index, bmp)
                    bmp
                }
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    if (pageCount <= 0) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingIndicator()
        }
        return
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
    val visiblePage by remember(continuousMode, singlePageIndex, listState) {
        derivedStateOf {
            if (continuousMode) listState.firstVisibleItemIndex else singlePageIndex
        }
    }

    LaunchedEffect(visiblePage) {
        onPageChanged(visiblePage)
    }

    Box(modifier.fillMaxSize()) {
        if (continuousMode) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding + 84.dp, start = 12.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(pageCount, key = { it }) { pageIdx ->
                    var pageBmp by remember(uri, pageIdx) { mutableStateOf(bitmapCache.get(pageIdx)) }
                    LaunchedEffect(uri, pageIdx) {
                        if (pageBmp == null) {
                            pageBmp = renderPage(pageIdx, 1440)
                        }
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = Color.White,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val bmp = pageBmp
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "第 ${pageIdx + 1} 页",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.707f)
                                    .background(colors.surfaceContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingIndicator(modifier = Modifier.size(32.dp))
                            }
                        }
                    }
                }
            }
        } else {
            var pageBmp by remember(uri, singlePageIndex) { mutableStateOf(bitmapCache.get(singlePageIndex)) }
            LaunchedEffect(uri, singlePageIndex) {
                pageBmp = renderPage(singlePageIndex, 2000)
            }
            ZoomBox(Modifier.fillMaxSize()) {
                val bmp = pageBmp
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "第 ${singlePageIndex + 1} 页",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingIndicator()
                    }
                }
            }
        }

        // 底部 M3E 悬浮页码与模式工具条
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showJumpSlider && pageCount > 1) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.94f),
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("1", style = MaterialTheme.typography.labelSmall)
                        val sliderState = remember(pageCount) {
                            androidx.compose.material3.SliderState(
                                value = visiblePage.toFloat(),
                                trackRange = 0f..(pageCount - 1).toFloat(),
                            )
                        }
                        androidx.compose.runtime.SideEffect {
                            if (!sliderState.isDragging) sliderState.value = visiblePage.toFloat()
                        }
                        Slider(
                            state = sliderState,
                            onValueChange = { v ->
                                val idx = v.toInt().coerceIn(0, pageCount - 1)
                                singlePageIndex = idx
                                if (continuousMode) scope.launch { listState.scrollToItem(idx) }
                            },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        )
                        Text("$pageCount", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = colors.surfaceContainerHigh.copy(alpha = 0.92f),
                tonalElevation = 4.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            val target = (visiblePage - 1).coerceAtLeast(0)
                            singlePageIndex = target
                            if (continuousMode) scope.launch { listState.animateScrollToItem(target) }
                        },
                        enabled = visiblePage > 0,
                    ) {
                        Icon(BrandyIcons.ChevronLeft, "上一页", modifier = Modifier.size(20.dp))
                    }
                    Surface(
                        onClick = { showJumpSlider = !showJumpSlider },
                        shape = CircleShape,
                        color = Color.Transparent,
                    ) {
                        AnimatedContent("${visiblePage + 1} / $pageCount", label = "pdfCounter") { txt ->
                            Text(
                                text = txt,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            val target = (visiblePage + 1).coerceAtMost(pageCount - 1)
                            singlePageIndex = target
                            if (continuousMode) scope.launch { listState.animateScrollToItem(target) }
                        },
                        enabled = visiblePage + 1 < pageCount,
                    ) {
                        Icon(BrandyIcons.ChevronRight, "下一页", modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(2.dp))
                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            if (continuousMode) {
                                singlePageIndex = visiblePage
                                continuousMode = false
                            } else {
                                continuousMode = true
                                scope.launch { listState.scrollToItem(singlePageIndex) }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (continuousMode) BrandyIcons.GridView else BrandyIcons.ListView,
                            contentDescription = if (continuousMode) "切换单页缩放" else "切换连续滚动",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }
    }
}
