package com.glassous.brandy.feature.chat

import android.app.DownloadManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.glassous.brandy.AppContainer
import com.glassous.brandy.data.local.MessageEntity
import com.glassous.brandy.ui.MessageBody
import com.glassous.brandy.ui.MessageFile
import com.glassous.brandy.ui.components.ChatAnchor
import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.components.SheetAction
import com.glassous.brandy.ui.components.chatPress
import com.glassous.brandy.ui.components.preview.UnifiedFilePreview
import com.glassous.brandy.ui.components.preview.UnifiedPreviewSource
import com.glassous.brandy.ui.components.preview.UnifiedPreviewStage
import com.glassous.brandy.ui.components.previewType
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.brandy.ui.inferFileType
import com.glassous.brandy.ui.parseMessage
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.glescompose.navigation.LocalSecondaryAnimatedVisibilityScope
import com.glassous.glescompose.navigation.LocalSharedTransitionScope
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun MessageBody.attachments(): List<MessageFile> = when {
    kind == "share" && !isFolder -> listOf(MessageFile(title, fileSize, inferFileType(title, ""), url, fileId = fileId))
    else -> files
}

internal val MessageFile.visual: Boolean
    get() = fileType == "image" || fileType == "video" || name.endsWith(".gif", ignoreCase = true)

internal val MessageFile.downloadable: Boolean
    get() = !uploading && (url.startsWith("https://") || url.startsWith("http://"))

internal data class MediaKey(val message: String, val index: Int) {
    val token get() = "chat-attachment:$message:$index"
}

internal data class GalleryItem(val key: MediaKey, val file: MessageFile)

// Only tiles still composed in this conversation retain their decoded poster.
internal class ChatThumbnails {
    val painters = mutableStateMapOf<MediaKey, Painter>()
}
internal val LocalChatThumbnails = staticCompositionLocalOf<ChatThumbnails> { error("Missing chat timeline") }

internal class ChatGallery private constructor(
    val items: List<GalleryItem>, val initial: Int, val thumbnails: ChatThumbnails,
) {
    var current by mutableStateOf(items[initial].key)
    var hasPaged by mutableStateOf(false)
    var unavailable by mutableStateOf(emptySet<String>())
    var closed by mutableStateOf(false)
    var targetBounds by mutableStateOf<Pair<MediaKey, Rect>?>(null)
    // -1: target message/tile lies above the viewport; 0: visible (shared element); 1: below the viewport.
    var exitDirection by mutableIntStateOf(0)

    companion object {
        fun open(messages: List<MessageEntity>, key: MediaKey, thumbnails: ChatThumbnails): ChatGallery? {
            val items = buildList {
                for (message in messages) {
                    if (message.recalled || !message.content.trimStart().startsWith("{")) continue
                    parseMessage(message.content).attachments().forEachIndexed { index, file ->
                        if (!file.uploading) add(GalleryItem(MediaKey(message.localId, index), file))
                    }
                }
            }
            val page = items.indexOfFirst { it.key == key }
            return if (page < 0) null else ChatGallery(items, page, thumbnails)
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AttachmentTile(
    id: MediaKey, file: MessageFile, gallery: ChatGallery?,
    onClick: () -> Unit, onHold: (ChatAnchor) -> Unit,
) {
    val shared = LocalSharedTransitionScope.current
    val selected = gallery?.current == id
    val shareVisible = !selected || gallery.exitDirection != 0
    val travel = if (shared == null) Modifier else with(shared) {
        Modifier.sharedElementWithCallerManagedVisibility(
            sharedContentState = rememberSharedContentState(id.token),
            visible = shareVisible,
            boundsTransform = GlesMotion.sharedBoundsTransform,
            clipInOverlayDuringTransition = OverlayClip(RectangleShape),
            zIndexInOverlay = 32f,
        )
    }
    // Attach the observer on selection so an already visible tile also reports its bounds.
    val track = if (selected) Modifier.onGloballyPositioned { coordinates ->
        gallery.targetBounds = id to Rect(coordinates.positionInRoot(), coordinates.size.toSize())
    } else Modifier
    Box(track) {
        val shape = RoundedCornerShape(16.dp)
        if (file.visual && file.url.isNotBlank()) {
            Box(
                Modifier.width(222.dp).heightIn(min = 132.dp, max = 288.dp)
                    .chatPress(onClick, onHold, liftBackground = false).clip(shape),
                contentAlignment = Alignment.Center,
            ) {
                MediaTile(id, file, travel, selected)
            }
        } else {
            Surface(
                Modifier.chatPress(onClick, onHold, liftBackground = false),
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Box(Modifier.padding(12.dp)) {
                    FileCard(
                        bundleFileIcon(file),
                        file.name.ifBlank { "文件" },
                        if (file.uploading) "上传中 ${file.progress}%" else formatFileSize(file.size),
                        iconModifier = travel,
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.MediaTile(id: MediaKey, file: MessageFile, travel: Modifier, selected: Boolean) {
    val thumbnails = LocalChatThumbnails.current
    val context = LocalContext.current
    val video = file.fileType == "video"
    val gif = file.name.endsWith(".gif", true) || file.url.substringBefore('?').endsWith(".gif", true)
    val request = remember(file.url, video, context) {
        ImageRequest.Builder(context).data(file.url).apply {
            if (video) videoFrameMillis(0)
        }.build()
    }
    DisposableEffect(id, file.url) {
        onDispose { thumbnails.painters.remove(id) }
    }
    var failed by remember(file.url) { mutableStateOf(false) }
    AsyncImage(
        model = request, contentDescription = file.name, contentScale = ContentScale.Crop,
        modifier = travel.fillMaxWidth().heightIn(min = 132.dp, max = 288.dp)
            .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        onError = { failed = true },
        onSuccess = { thumbnails.painters[id] = it.painter; failed = false },
    )
    if (selected) return
    if (video) {
        Icon(
            BrandyIcons.PlayCircle, "播放视频",
            Modifier.size(46.dp).background(Color.Black.copy(.38f), RoundedCornerShape(50)),
            tint = Color.White,
        )
    } else if (failed) {
        Icon(BrandyIcons.BrokenImage, "加载失败", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val tag = when {
        file.uploading -> "发送中 ${file.progress}%"
        gif -> "GIF"
        else -> null
    }
    if (tag != null) {
        Text(
            tag,
            Modifier.align(Alignment.BottomStart).padding(8.dp)
                .background(Color.Black.copy(.55f), RoundedCornerShape(8.dp))
                .padding(horizontal = 7.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun MediaPreview(gallery: ChatGallery, container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val autoFloat by container.prefs.autoFloatOnBack.collectAsStateWithLifecycle()
    val (_, launchExternal) = com.glassous.brandy.ui.components.preview.rememberExternalOpenLauncher()
    val initialIndex = remember(gallery) {
        gallery.items.indexOfFirst { it.key == gallery.current }.takeIf { it >= 0 } ?: gallery.initial
    }
    val pager = rememberPagerState(initialPage = initialIndex) { gallery.items.size }
    var showActions by remember { mutableStateOf(false) }
    var showTopBar by remember { mutableStateOf(true) }
    var savedToDrive by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(gallery) {
        gallery.closed = false
        container.previewSession.setFullScreenActive()
    }
    DisposableEffect(gallery) {
        onDispose { gallery.closed = true }
    }
    LaunchedEffect(pager, gallery) {
        snapshotFlow { pager.settledPage }.collect { index ->
            val id = gallery.items[index].key
            if (id != gallery.current) {
                gallery.hasPaged = true
                gallery.targetBounds = null
                gallery.current = id
            }
            showTopBar = true
        }
    }
    val current = gallery.items[pager.currentPage]
    val currentType = remember(current.file.name) { previewType(current.file.name) }
    val audioQueue = remember(gallery) {
        gallery.items.mapNotNull { item ->
            val f = item.file
            if (f.downloadable && previewType(f.name) == PreviewType.Audio) {
                com.glassous.brandy.feature.preview.media.MediaQueueEntry(
                    id = f.url,
                    uri = Uri.parse(f.url),
                    title = f.name,
                    isVideo = false,
                    size = f.size,
                    subtitle = formatFileSize(f.size),
                    ext = f.name.substringAfterLast('.', "").lowercase(),
                )
            } else null
        }
    }
    val stageBg = if (currentType.isVisualMedia) Color.Black else MaterialTheme.colorScheme.background
    val page = LocalSecondaryAnimatedVisibilityScope.current
    val shared = LocalSharedTransitionScope.current
    val isExiting = page?.transition?.targetState == EnterExitState.PostExit
    val lockedExitDirection = remember(gallery) { mutableIntStateOf(0) }
    SideEffect {
        if (!isExiting) {
            lockedExitDirection.intValue = gallery.exitDirection
        }
    }
    val effectiveExitDir = lockedExitDirection.intValue
    val canShareReturn = effectiveExitDir == 0
    val flyOutProgress by (if (page != null && effectiveExitDir != 0) {
        page.transition.animateFloat(
            transitionSpec = {
                tween(
                    durationMillis = GlesMotion.SecondaryExitMillis,
                    easing = GlesMotion.EmphasizedAccelerate,
                )
            },
            label = "mediaDirectionalExit",
        ) { state -> if (state == EnterExitState.PostExit) 1f else 0f }
    } else {
        remember { mutableFloatStateOf(0f) }
    })
    val moving = page != null && (
        page.transition.currentState != EnterExitState.Visible ||
            page.transition.targetState != EnterExitState.Visible
        )

    fun minimizeAndBack() {
        val file = current.file
        if (file.downloadable && currentType.isMedia) {
            container.previewSession.minimize(
                com.glassous.brandy.feature.preview.floating.FloatingPreviewSession(
                    id = file.url,
                    name = file.name.ifBlank { "文件" },
                    size = file.size,
                    type = currentType,
                    detail = formatFileSize(file.size),
                    restoreRoute = com.glassous.brandy.navigation.BrandyRoute.Media(gallery),
                    subtitleHint = com.glassous.brandy.ui.components.preview.previewTypeLabel(currentType),
                ),
                startExpanded = currentType == PreviewType.Video,
            )
        }
        onBack()
    }

    fun handleBack() {
        if (autoFloat && current.file.downloadable && currentType.isMedia) {
            minimizeAndBack()
        } else {
            if (currentType.isMedia) container.media.stopAndClear()
            onBack()
        }
    }

    androidx.activity.compose.BackHandler(enabled = !showActions) {
        handleBack()
    }

    fun downloadCurrent(file: MessageFile) {
        if (!file.downloadable) {
            Toast.makeText(context, "文件地址不可用", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val filename = file.name.ifBlank { "brandy_file" }.replace(Regex("[\\\\/\\u0000-\\u001F]"), "_")
            val request = DownloadManager.Request(Uri.parse(file.url)).setTitle(filename)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
        }.onSuccess {
            Toast.makeText(context, "已加入系统下载", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "下载失败", Toast.LENGTH_SHORT).show()
        }
    }

    fun openExternal(file: MessageFile, forceChooser: Boolean = false) {
        if (!file.downloadable) return
        launchExternal(
            UnifiedPreviewSource.Remote(file.url, container.api.http),
            file.name.ifBlank { "brandy_file" },
            file.size,
            forceChooser,
        )
    }

    UnifiedPreviewStage(
        backgroundColor = stageBg,
        onBack = ::handleBack,
        showTopBar = showTopBar,
        topBarModifier = Modifier.graphicsLayer {
            if (effectiveExitDir != 0 && flyOutProgress > 0f) {
                alpha = (1f - flyOutProgress * 2f).coerceIn(0f, 1f)
            }
        },
        capsuleActions = {
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = { openExternal(current.file, forceChooser = false) },
                enabled = current.file.downloadable,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(BrandyIcons.OpenInNew, "用默认应用打开", modifier = Modifier.size(20.dp))
            }
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = { downloadCurrent(current.file) },
                enabled = current.file.downloadable,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(BrandyIcons.Download, "下载到设备", modifier = Modifier.size(20.dp))
            }
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = { showActions = true },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(BrandyIcons.MoreVert, "文件详情与操作", modifier = Modifier.size(20.dp))
            }
        },
    ) {
        HorizontalPager(
            state = pager,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (effectiveExitDir != 0 && flyOutProgress > 0f) {
                        translationY = effectiveExitDir * size.height * 0.58f * flyOutProgress
                        val scale = 1f - 0.24f * flyOutProgress
                        scaleX = scale
                        scaleY = scale
                        alpha = (1f - flyOutProgress * 1.15f).coerceIn(0f, 1f)
                    }
                },
            key = { gallery.items[it].key.token },
        ) { index ->
            val entry = gallery.items[index]
            val file = entry.file
            val selected = entry.key == gallery.current
            val thumb = gallery.thumbnails.painters[entry.key]
            val fileType = remember(file.name) { previewType(file.name) }
            val attachShared = shared != null && page != null && selected && canShareReturn &&
                (!gallery.hasPaged || isExiting)
            val travel = if (!attachShared) Modifier else with(shared) {
                Modifier.sharedElement(
                    sharedContentState = rememberSharedContentState(entry.key.token),
                    animatedVisibilityScope = page,
                    boundsTransform = GlesMotion.sharedBoundsTransform,
                    clipInOverlayDuringTransition = OverlayClip(RectangleShape),
                    zIndexInOverlay = 32f,
                )
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    entry.key.message in gallery.unavailable -> Text(
                        "消息已撤回或不可用",
                        color = if (fileType.isVisualMedia) Color.White else MaterialTheme.colorScheme.onBackground,
                    )
                    !file.downloadable -> FileDetails(file, travel, failed = false)
                    else -> UnifiedFilePreview(
                        name = file.name,
                        size = file.size,
                        detail = formatFileSize(file.size),
                        source = UnifiedPreviewSource.Remote(file.url, container.api.http),
                        onClose = ::handleBack,
                        onPrimaryAction = { downloadCurrent(file) },
                        onOpenWithDefaultApp = { openExternal(file, forceChooser = false) },
                        onChromeVisibilityChanged = { if (selected) showTopBar = it },
                        onMinimizeToFloat = ::minimizeAndBack,
                        mediaQueue = if (fileType == PreviewType.Audio) audioQueue else null,
                        isActive = selected,
                        moving = moving,
                        travelModifier = travel,
                        poster = thumb,
                    )
                }
            }
        }
    }

    if (showActions) {
        val file = current.file
        val alreadySaved = file.cosKey.isNotBlank() && file.cosKey in savedToDrive
        FloatingBottomSheet(onDismissRequest = { showActions = false }, sheetState = rememberFloatingBottomSheetState()) {
            var checkedSaved by remember(file.cosKey) { mutableStateOf(alreadySaved) }
            LaunchedEffect(file.cosKey) {
                if (file.cosKey.startsWith("chat/") && !checkedSaved) {
                    try {
                        if (container.service.checkChatTransfer(file.cosKey)) {
                            checkedSaved = true
                            savedToDrive = savedToDrive + file.cosKey
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Keep the action available if status check fails.
                    }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = handleTopInset, bottom = 16.dp),
            ) {
                Text(file.name.ifBlank { "文件" }, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
                Text(
                    buildList {
                        add(com.glassous.brandy.ui.components.preview.previewTypeLabel(previewType(file.name)))
                        if (file.size > 0L) add(formatFileSize(file.size))
                    }.joinToString(" · "),
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (file.downloadable) {
                    SheetAction(BrandyIcons.OpenInNew, "用默认应用打开") {
                        showActions = false
                        openExternal(file, forceChooser = false)
                    }
                    SheetAction(BrandyIcons.Share, "选择其他应用打开") {
                        showActions = false
                        openExternal(file, forceChooser = true)
                    }
                    if (previewType(file.name).isMedia) {
                        SheetAction(BrandyIcons.SouthWest, "收起为应用内悬浮窗") {
                            showActions = false
                            minimizeAndBack()
                        }
                    }
                    SheetAction(BrandyIcons.Download, "下载到设备") {
                        showActions = false
                        downloadCurrent(file)
                    }
                    SheetAction(BrandyIcons.Copy, "复制链接") {
                        showActions = false
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("文件链接", file.url)))
                            Toast.makeText(context, "已复制链接", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                if (file.cosKey.startsWith("chat/")) {
                    SheetAction(BrandyIcons.CloudUpload, if (checkedSaved) "已转存至云盘" else "转存至云盘") {
                        showActions = false
                        if (!checkedSaved) {
                            scope.launch {
                                val result = runCatching {
                                    container.service.saveChatFileToDisk(file.cosKey, file.name, file.size)
                                }
                                result.onSuccess {
                                    savedToDrive = savedToDrive + file.cosKey
                                    Toast.makeText(context, "已转存至云盘", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "转存失败", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                }
                if (file.fileType == "image" && file.downloadable) {
                    SheetAction(BrandyIcons.Emoji, "添加到表情包") {
                        showActions = false
                        scope.launch {
                            runCatching { container.service.addSticker(file.url) }
                                .onSuccess { Toast.makeText(context, "已添加到表情包", Toast.LENGTH_SHORT).show() }
                                .onFailure { err -> Toast.makeText(context, err.message ?: "添加表情失败", Toast.LENGTH_SHORT).show() }
                        }
                    }
                }
                SheetAction(BrandyIcons.Close, "退出并关闭预览") {
                    showActions = false
                    container.previewSession.dismissAndClose(stopMedia = true)
                    onBack()
                }
            }
        }
    }
}
