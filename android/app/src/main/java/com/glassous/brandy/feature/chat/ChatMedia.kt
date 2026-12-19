package com.glassous.brandy.feature.chat

import android.net.Uri
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.RectangleShape
import com.glassous.glescompose.motion.GlesMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.glassous.brandy.data.local.MessageEntity
import com.glassous.brandy.ui.MessageBody
import com.glassous.brandy.ui.MessageFile
import com.glassous.brandy.ui.components.ChatAnchor
import com.glassous.brandy.ui.components.PlayerPreview
import com.glassous.brandy.ui.components.chatPress
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.inferFileType
import com.glassous.brandy.ui.parseMessage
import com.glassous.glescompose.navigation.LocalSecondaryAnimatedVisibilityScope
import com.glassous.glescompose.navigation.LocalSharedTransitionScope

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
    var hasPaged = false
    var unavailable by mutableStateOf(emptySet<String>())
    var closed by mutableStateOf(false)
    var targetBounds by mutableStateOf<Pair<MediaKey, Rect>?>(null)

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
    val travel = if (shared == null) Modifier else with(shared) {
        Modifier.sharedElementWithCallerManagedVisibility(
            sharedContentState = rememberSharedContentState(id.token),
            visible = !selected,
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
            Box(Modifier.width(222.dp).heightIn(min = 132.dp, max = 288.dp)
                .chatPress(onClick, onHold).clip(shape), contentAlignment = Alignment.Center) {
                MediaTile(id, file, travel, selected)
            }
        } else {
            Surface(Modifier.chatPress(onClick, onHold), shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Box(Modifier.padding(12.dp)) {
                    FileCard(bundleFileIcon(file), file.name.ifBlank { "文件" },
                        if (file.uploading) "上传中 ${file.progress}%" else formatFileSize(file.size),
                        iconModifier = travel)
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
        Icon(Icons.Outlined.PlayCircleOutline, "播放视频", Modifier.size(46.dp)
            .background(Color.Black.copy(.38f), RoundedCornerShape(50)), tint = Color.White)
    } else if (failed) {
        Icon(Icons.Outlined.BrokenImage, "加载失败", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val tag = when {
        file.uploading -> "发送中 ${file.progress}%"
        gif -> "GIF"
        else -> null
    }
    if (tag != null) {
        Text(tag, Modifier.align(Alignment.BottomStart).padding(8.dp)
            .background(Color.Black.copy(.55f), RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun MediaPreview(gallery: ChatGallery, onBack: () -> Unit) {
    val pager = rememberPagerState(initialPage = gallery.initial) { gallery.items.size }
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
        }
    }
    val current = gallery.items[pager.currentPage]
    val page = LocalSecondaryAnimatedVisibilityScope.current
    val shared = LocalSharedTransitionScope.current
    val moving = page != null && (page.transition.currentState != EnterExitState.Visible ||
        page.transition.targetState != EnterExitState.Visible || shared?.isTransitionActive == true)
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { gallery.items[it].key.token }) { index ->
                val entry = gallery.items[index]
                val file = entry.file
                val selected = entry.key == gallery.current
                val thumb = gallery.thumbnails.painters[entry.key]
                val travel = if (shared == null || page == null || !selected) Modifier else with(shared) {
                    Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(entry.key.token),
                        animatedVisibilityScope = page,
                        boundsTransform = GlesMotion.sharedBoundsTransform,
                        clipInOverlayDuringTransition = OverlayClip(RectangleShape),
                        zIndexInOverlay = 32f,
                    )
                }
                var failed by remember(file.url) { mutableStateOf(false) }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when {
                        entry.key.message in gallery.unavailable -> Text("消息已撤回或不可用")
                        !file.visual || !file.downloadable || failed -> FileDetails(file, travel, failed)
                        file.fileType == "video" -> {
                            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 58.dp, bottom = 12.dp)) {
                                Box(Modifier.fillMaxSize().padding(bottom = 48.dp), contentAlignment = Alignment.Center) {
                                    if (thumb != null) {
                                        Image(thumb, file.name, travel.aspectRatio(thumb.ratio()), contentScale = ContentScale.Crop)
                                    } else {
                                        AsyncImage(file.url, file.name, travel.fillMaxSize(), contentScale = ContentScale.Fit)
                                    }
                                }
                                if (selected && !moving) {
                                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                                        PlayerPreview(Uri.parse(file.url), video = true, fail = { failed = true }, fullScreen = true)
                                    }
                                }
                            }
                        }
                        else -> ZoomableMedia(file, thumb, travel, moving, onError = { failed = true })
                    }
                }
            }
            Row(Modifier.statusBarsPadding().fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
                Text(current.file.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall)
                Text("${pager.currentPage + 1} / ${gallery.items.size}", Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private fun Painter.ratio(): Float {
    val size = intrinsicSize
    return if (size.isSpecified && size.height > 0f && size.width > 0f) size.width / size.height else 1f
}

@Composable
private fun ZoomableMedia(file: MessageFile, thumb: Painter?, travel: Modifier, moving: Boolean, onError: () -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    fun applyZoom(center: Offset, scale: Float, movement: Offset) {
        val previous = zoom
        zoom = (zoom * scale).coerceIn(1f, 5f)
        val x = bounds.width * (zoom - 1f) / 2f
        val y = bounds.height * (zoom - 1f) / 2f
        val pivot = if (center.isSpecified) center - bounds.toSize().center else Offset.Zero
        val shifted = pivot + (pan - pivot) * (zoom / previous) + movement
        pan = Offset(shifted.x.coerceIn(-x, x), shifted.y.coerceIn(-y, y))
    }
    val transform = rememberTransformableState { center, scale, movement, _ ->
        applyZoom(center, scale, movement)
    }
    Box(Modifier.fillMaxSize().onSizeChanged { bounds = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    applyZoom(it, if (zoom > 1f) 1f / zoom else 2.5f, Offset.Zero)
                })
            }
            .transformable(state = transform, canPan = { zoom > 1f })
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = pan.x
                translationY = pan.y
            }, contentAlignment = Alignment.Center) {
        // Keep the decoded thumbnail in the shared layer until the bounds stop changing.
        // The full-resolution request can finish at any time without replacing it mid-flight.
        val frame = if (thumb == null) travel.fillMaxSize() else travel.aspectRatio(thumb.ratio())
        Box(frame) {
            AsyncImage(model = file.url, contentDescription = file.name,
                contentScale = if (thumb == null) ContentScale.Fit else ContentScale.Crop,
                placeholder = thumb, onError = { onError() },
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (moving && thumb != null) 0f else 1f })
            if (moving && thumb != null) Image(thumb, file.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}
