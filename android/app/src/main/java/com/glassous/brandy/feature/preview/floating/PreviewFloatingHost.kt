package com.glassous.brandy.feature.preview.floating

import android.view.TextureView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glassous.brandy.AppContainer
import com.glassous.brandy.feature.preview.media.MediaPlaybackState
import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.components.SuppressLiquidGlass
import com.glassous.brandy.ui.components.preview.audio.AlbumDynamicExpressiveTheme
import com.glassous.brandy.ui.components.preview.audio.formatMediaClock
import com.glassous.brandy.ui.components.preview.previewGlyphFor
import com.glassous.brandy.ui.components.preview.video.MiniEqualizerBars
import com.glassous.brandy.ui.components.preview.video.MorphingPlayPauseIcon
import com.glassous.brandy.ui.components.preview.video.MorphingVolumeIcon
import com.glassous.brandy.ui.icons.BrandyIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 全局应用内悬浮窗宿主：
 * - 折叠态：贴边灵动胶囊（拖拽自由移动、松手弹簧吸边、拖至底部磁吸关闭区销毁）
 * - 展开态：可交互迷你悬浮窗（音频带动态专辑配色与波浪进度控制、视频实时 TextureView 播放、文档/图片快览与一键全屏恢复）
 * - 媒体退后台时自动隐藏，转交后台通知 + Android 16 实况通知胶囊
 */
@Composable
internal fun PreviewFloatingHost(
    container: AppContainer,
    modifier: Modifier = Modifier,
) {
    val floatState by container.previewSession.state.collectAsStateWithLifecycle()
    val mediaState by container.media.state.collectAsStateWithLifecycle()
    val session = floatState.session

    // 视频在展开悬浮窗播放时关闭液态玻璃背景采样防闪烁
    val expandedVideoActive = floatState.visibleInApp &&
        floatState.mode == FloatingWindowMode.ExpandedCard &&
        session?.type == PreviewType.Video
    SuppressLiquidGlass(active = expandedVideoActive)

    if (!floatState.visibleInApp || session == null || !session.type.isMedia) return

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        val screenW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val screenH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val edgeMarginPx = with(density) { 12.dp.toPx() }

        val cardWidthDp by animateDpAsState(
            targetValue = when (floatState.mode) {
                FloatingWindowMode.CollapsedPill -> 174.dp
                FloatingWindowMode.ExpandedCard -> when (session.type) {
                    PreviewType.Audio -> 312.dp
                    PreviewType.Video -> if (floatState.videoExpandedLarge) 304.dp else 244.dp
                    else -> 244.dp
                }
                FloatingWindowMode.Hidden -> 0.dp
            },
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "floatW",
        )
        val cardWidthPx = with(density) { cardWidthDp.toPx() }
        val approxHeightPx = with(density) {
            when (floatState.mode) {
                FloatingWindowMode.CollapsedPill -> 52.dp.toPx()
                FloatingWindowMode.ExpandedCard -> when (session.type) {
                    PreviewType.Audio -> 148.dp.toPx()
                    PreviewType.Video -> if (floatState.videoExpandedLarge) 186.dp.toPx() else 150.dp.toPx()
                    else -> 150.dp.toPx()
                }
                FloatingWindowMode.Hidden -> 0f
            }
        }

        val targetX = if (floatState.dockEdge == FloatingDockEdge.Left) {
            edgeMarginPx
        } else {
            (screenW - cardWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        }
        val targetY = (floatState.verticalFraction * screenH - approxHeightPx / 2f)
            .coerceIn(edgeMarginPx, (screenH - approxHeightPx - edgeMarginPx).coerceAtLeast(edgeMarginPx))

        val offsetX = remember { Animatable(targetX) }
        val offsetY = remember { Animatable(targetY) }
        var dragging by remember { mutableStateOf(false) }
        var overDismissZone by remember { mutableStateOf(false) }
        var lastHapticInZone by remember { mutableStateOf(false) }

        val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        LaunchedEffect(targetX, targetY, dragging) {
            if (!dragging) {
                launch { offsetX.animateTo(targetX, spatialSpec) }
                launch { offsetY.animateTo(targetY, spatialSpec) }
            }
        }

        // 底部磁吸关闭区（仅拖拽时浮现）
        AnimatedVisibility(
            visible = dragging,
            enter = fadeIn() + scaleIn(initialScale = 0.8f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp),
        ) {
            val scale by animateFloatAsState(
                targetValue = if (overDismissZone) 1.15f else 1f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "dismissScale",
            )
            Surface(
                shape = CircleShape,
                color = if (overDismissZone) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
                tonalElevation = 8.dp,
                modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        BrandyIcons.Close,
                        contentDescription = null,
                        tint = if (overDismissZone) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (overDismissZone) "松手关闭悬浮窗" else "拖至此处关闭",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (overDismissZone) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // 悬浮窗主体
        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
                .width(cardWidthDp)
                .pointerInput(screenW, screenH, cardWidthPx, approxHeightPx) {
                    detectDragGestures(
                        onDragStart = {
                            dragging = true
                            overDismissZone = false
                            lastHapticInZone = false
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                val nx = (offsetX.value + dragAmount.x).coerceIn(0f, (screenW - cardWidthPx).coerceAtLeast(0f))
                                val ny = (offsetY.value + dragAmount.y).coerceIn(0f, (screenH - approxHeightPx).coerceAtLeast(0f))
                                offsetX.snapTo(nx)
                                offsetY.snapTo(ny)
                                val centerX = nx + cardWidthPx / 2f
                                val bottomY = ny + approxHeightPx
                                val inZone = bottomY > screenH * 0.84f && centerX in (screenW * 0.25f)..(screenW * 0.75f)
                                overDismissZone = inZone
                                if (inZone && !lastHapticInZone) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                lastHapticInZone = inZone
                            }
                        },
                        onDragEnd = {
                            val shouldDismiss = overDismissZone
                            dragging = false
                            overDismissZone = false
                            if (shouldDismiss) {
                                container.previewSession.dismissAndClose(stopMedia = true)
                            } else {
                                val centerX = offsetX.value + cardWidthPx / 2f
                                val nextEdge = if (centerX < screenW / 2f) FloatingDockEdge.Left else FloatingDockEdge.Right
                                val nextVFrac = ((offsetY.value + approxHeightPx / 2f) / screenH).coerceIn(0.14f, 0.84f)
                                container.previewSession.updateDockPosition(nextEdge, nextVFrac)
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            overDismissZone = false
                        },
                    )
                },
        ) {
            val fastEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            AnimatedContent(
                targetState = floatState.mode,
                transitionSpec = {
                    (fadeIn(fastEffects) + scaleIn(initialScale = 0.90f))
                        .togetherWith(fadeOut(fastEffects) + scaleOut(targetScale = 0.90f))
                },
                label = "floatModeMorph",
            ) { mode ->
                when (mode) {
                    FloatingWindowMode.CollapsedPill -> CollapsedFloatingPill(
                        session = session,
                        mediaState = mediaState,
                        onExpand = { container.previewSession.expand() },
                        onTogglePlay = { container.media.togglePlayPause() },
                        onClose = { container.previewSession.dismissAndClose(stopMedia = true) },
                    )
                    FloatingWindowMode.ExpandedCard -> when (session.type) {
                        PreviewType.Video -> ExpandedVideoFloatingCard(
                            session = session,
                            mediaState = mediaState,
                            large = floatState.videoExpandedLarge,
                            container = container,
                        )
                        else -> ExpandedAudioFloatingCard(
                            session = session,
                            mediaState = mediaState,
                            container = container,
                        )
                    }
                    FloatingWindowMode.Hidden -> Unit
                }
            }
        }
    }
}

@Composable
private fun CollapsedFloatingPill(
    session: FloatingPreviewSession,
    mediaState: MediaPlaybackState,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accentColor = mediaState.seedColorArgb?.let { Color(it) } ?: colors.primary

    Surface(
        onClick = onExpand,
        shape = CircleShape,
        color = colors.surfaceContainerHigh.copy(alpha = 0.94f),
        tonalElevation = 8.dp,
        modifier = Modifier
            .height(52.dp)
            .shadow(10.dp, CircleShape)
            .border(1.dp, accentColor.copy(alpha = 0.35f), CircleShape),
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // 左侧专辑封面 / 媒体图标
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = mediaState.albumArt
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = previewGlyphFor(session.name),
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // 中部播放状态与时间
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniEqualizerBars(
                        playing = mediaState.isPlaying,
                        color = colors.primary,
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        text = if (mediaState.isPlaying) "播放中" else "已暂停",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        maxLines = 1,
                    )
                }
                Text(
                    text = formatMediaClock(mediaState.positionMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            // 右侧快捷操作：播放/暂停 + 窗内直接关闭
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = onTogglePlay,
                modifier = Modifier.size(30.dp),
            ) {
                MorphingPlayPauseIcon(
                    playing = mediaState.isPlaying,
                    tint = colors.onSurface,
                    modifier = Modifier.size(17.dp),
                )
            }
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = onClose,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = BrandyIcons.Close,
                    contentDescription = "关闭悬浮窗",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun ExpandedAudioFloatingCard(
    session: FloatingPreviewSession,
    mediaState: MediaPlaybackState,
    container: AppContainer,
) {
    AlbumDynamicExpressiveTheme(
        seedArgb = mediaState.seedColorArgb,
        fallbackKey = mediaState.trackTitle.ifBlank { session.name },
    ) {
        val colors = MaterialTheme.colorScheme
        val progress = if (mediaState.durationMs > 0L) {
            (mediaState.positionMs.toFloat() / mediaState.durationMs).coerceIn(0f, 1f)
        } else 0f

        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerHigh.copy(alpha = 0.96f),
            tonalElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .shadow(16.dp, MaterialTheme.shapes.extraLarge)
                .border(1.dp, colors.primary.copy(alpha = 0.25f), MaterialTheme.shapes.extraLarge),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.primaryContainer)
                            .clickable { container.previewSession.requestRestoreFullScreen() },
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = mediaState.albumArt
                        if (bmp != null) {
                            Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Icon(BrandyIcons.Headphones, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(22.dp))
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { container.previewSession.requestRestoreFullScreen() },
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = mediaState.trackTitle.ifBlank { session.name },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${formatMediaClock(mediaState.positionMs)} / ${formatMediaClock(mediaState.durationMs)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.onSurfaceVariant,
                        )
                    }

                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { container.previewSession.collapse() }, modifier = Modifier.size(32.dp)) {
                        Icon(BrandyIcons.ExpandMore, "折叠为胶囊", modifier = Modifier.size(18.dp))
                    }
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { container.previewSession.requestRestoreFullScreen() }, modifier = Modifier.size(32.dp)) {
                        Icon(BrandyIcons.NorthEast, "恢复全屏", modifier = Modifier.size(16.dp))
                    }
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { container.previewSession.dismissAndClose(stopMedia = true) }, modifier = Modifier.size(32.dp)) {
                        Icon(BrandyIcons.Close, "关闭", modifier = Modifier.size(16.dp))
                    }
                }

                LinearWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.primary,
                    trackColor = colors.secondaryContainer.copy(alpha = 0.65f),
                    amplitude = { if (mediaState.isPlaying) 0.8f else 0f },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { container.media.seekBy(-15_000L) }, modifier = Modifier.size(36.dp)) {
                        Icon(BrandyIcons.ChevronLeft, "快退", modifier = Modifier.size(20.dp))
                    }
                    FilledIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = { container.media.togglePlayPause() },
                        modifier = Modifier.size(42.dp),
                    ) {
                        MorphingPlayPauseIcon(playing = mediaState.isPlaying, modifier = Modifier.size(20.dp))
                    }
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { container.media.seekBy(15_000L) }, modifier = Modifier.size(36.dp)) {
                        Icon(BrandyIcons.ChevronRight, "快进", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedVideoFloatingCard(
    session: FloatingPreviewSession,
    mediaState: MediaPlaybackState,
    large: Boolean,
    container: AppContainer,
) {
    var showOverlay by remember { mutableStateOf(true) }
    val heightDp = if (large) 182.dp else 146.dp
    var textureRef by remember { mutableStateOf<TextureView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            textureRef?.let { container.media.detachVideoSurface(it) }
        }
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.Black,
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp)
            .shadow(18.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable { showOverlay = !showOverlay },
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        textureRef = tv
                        container.media.attachVideoSurface(tv)
                    }
                },
                update = { tv ->
                    textureRef = tv
                    container.media.attachVideoSurface(tv)
                },
                modifier = Modifier.fillMaxSize(),
            )

            AnimatedVisibility(visible = showOverlay, enter = fadeIn(), exit = fadeOut()) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.36f))) {
                    // 顶栏操作
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(onClick = { container.previewSession.toggleVideoCardSize() }, modifier = Modifier.size(32.dp)) {
                            Icon(BrandyIcons.GridView, "调整小窗大小", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { container.previewSession.collapse() }, modifier = Modifier.size(32.dp)) {
                            Icon(BrandyIcons.ExpandMore, "折叠为胶囊", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { container.previewSession.requestRestoreFullScreen() }, modifier = Modifier.size(32.dp)) {
                            Icon(BrandyIcons.NorthEast, "恢复全屏", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { container.previewSession.dismissAndClose(stopMedia = true) }, modifier = Modifier.size(32.dp)) {
                            Icon(BrandyIcons.Close, "关闭", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }

                    // 中央播放/暂停
                    Surface(
                        onClick = { container.media.togglePlayPause() },
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.52f),
                        modifier = Modifier.align(Alignment.Center).size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            MorphingPlayPauseIcon(playing = mediaState.isPlaying, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }

                    // 底部静音与时间码
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${formatMediaClock(mediaState.positionMs)} / ${formatMediaClock(mediaState.durationMs)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = Color.White,
                        )
                        IconButton(onClick = { container.media.toggleMute() }, modifier = Modifier.size(28.dp)) {
                            MorphingVolumeIcon(
                                level = if (mediaState.isMuted) 0f else 0.8f,
                                muted = mediaState.isMuted,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
