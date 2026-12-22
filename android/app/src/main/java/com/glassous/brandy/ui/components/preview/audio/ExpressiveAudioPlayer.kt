package com.glassous.brandy.ui.components.preview.audio

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glassous.brandy.feature.preview.media.BrandyMediaCoordinator
import com.glassous.brandy.feature.preview.media.MediaPlaybackState
import com.glassous.brandy.feature.preview.media.MediaQueueEntry
import com.glassous.brandy.feature.preview.media.MediaRepeatMode
import com.glassous.brandy.ui.components.preview.video.ImpulseSeekIcon
import com.glassous.brandy.ui.components.preview.video.MiniEqualizerBars
import com.glassous.brandy.ui.components.preview.video.MorphingPlayPauseIcon
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState

internal fun formatMediaClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * 全量 M3E 音频播放器：
 * - 专辑图 HCT 动态配色主题 + 有机呼吸氛围背景
 * - 封面弹簧缩放 / MaterialShapes.Cookie12Sided 无封面唱片形变 + 封面/声学信息切换
 * - M3E LinearWavyProgressIndicator 律动波浪可拖进度条 + 竖直细手柄
 * - M3E FilledIconToggleButton 形状翻转主播放键 + Canvas 顶点形变 Play↔Pause 图标
 * - M3E HorizontalFloatingToolbar 底部快捷控制坞（倍速 / 循环 / 定时关闭 / 播放队列 / 详情）
 */
@Composable
internal fun ExpressiveAudioPlayer(
    entry: MediaQueueEntry,
    queue: List<MediaQueueEntry>,
    coordinator: BrandyMediaCoordinator,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(entry.id, queue) {
        coordinator.playEntry(entry = entry, queue = queue, autoPlay = true)
    }

    val state by coordinator.state.collectAsStateWithLifecycle()
    val effectiveState = if (state.activeItem?.id == entry.id || state.queue.any { it.id == entry.id }) {
        state
    } else {
        MediaPlaybackState(
            activeItem = entry,
            queue = queue,
            isBuffering = true,
            trackTitle = entry.title.substringBeforeLast('.').ifBlank { entry.title },
            trackArtist = entry.subtitle,
        )
    }

    var showTechDetails by remember { mutableStateOf(false) }
    var showRemaining by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showTimerMenu by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var rewindPulse by remember { mutableIntStateOf(0) }
    var forwardPulse by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current

    AlbumDynamicExpressiveTheme(
        seedArgb = effectiveState.seedColorArgb,
        fallbackKey = effectiveState.trackTitle.ifBlank { entry.title },
    ) {
        val colors = MaterialTheme.colorScheme
        Box(modifier.fillMaxSize()) {
            AlbumAmbientBackdrop(playing = effectiveState.isPlaying)

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 60.dp, bottom = 18.dp, start = 24.dp, end = 24.dp),
            ) {
                val compactHeight = maxHeight < 580.dp
                val artworkSize = (minOf(maxWidth, maxHeight * 0.44f)).coerceIn(180.dp, 310.dp)
                val scrollMod = if (compactHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(scrollMod),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // 1. 封面 / 声学详情切换主舞台
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Spacer(Modifier.height(if (compactHeight) 4.dp else 12.dp))
                        AudioHeroStage(
                            state = effectiveState,
                            extBadge = (effectiveState.activeItem?.ext ?: entry.ext).uppercase(),
                            showDetails = showTechDetails,
                            onToggleDetails = { showTechDetails = !showTechDetails },
                            modifier = Modifier.size(artworkSize),
                        )

                        Spacer(Modifier.height(if (compactHeight) 16.dp else 24.dp))

                        // 曲目标题 + 歌手 + 声学品质徽章
                        Text(
                            text = effectiveState.trackTitle.ifBlank { entry.title },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .basicMarquee(iterations = Int.MAX_VALUE),
                        )
                        Spacer(Modifier.height(4.dp))
                        val subtitleLine = listOf(
                            effectiveState.trackArtist,
                            effectiveState.trackAlbum,
                        ).filter { it.isNotBlank() }.joinToString(" · ")
                        if (subtitleLine.isNotBlank()) {
                            Text(
                                text = subtitleLine,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }

                        val specLine = effectiveState.audioSpec.summary.ifBlank {
                            (effectiveState.activeItem?.ext ?: entry.ext).uppercase()
                        }
                        if (specLine.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = CircleShape,
                                color = colors.secondaryContainer.copy(alpha = 0.78f),
                                onClick = { showTechDetails = !showTechDetails },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    MiniEqualizerBars(
                                        playing = effectiveState.isPlaying,
                                        color = colors.onSecondaryContainer,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = specLine,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSecondaryContainer,
                                    )
                                }
                            }
                        }

                        // 断点续播提示条
                        AnimatedVisibility(visible = effectiveState.resumedFromMs > 5_000L && effectiveState.positionMs < effectiveState.resumedFromMs + 8_000L) {
                            TextButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = { coordinator.seekTo(0L) },
                                modifier = Modifier.padding(top = 4.dp),
                            ) {
                                Text("已从 ${formatMediaClock(effectiveState.resumedFromMs)} 续播 · 从头播放")
                            }
                        }
                    }

                    // 2. 律动波浪进度条 + M3E 播放主控区 + 浮动工具坞
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (effectiveState.error != null) {
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = colors.errorContainer,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = effectiveState.error,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        shapes = ButtonDefaults.shapes(),
                                        onClick = { coordinator.playEntry(entry, queue, autoPlay = true) },
                                    ) {
                                        Text("重试")
                                    }
                                }
                            }
                        }

                        WavyAudioScrubber(
                            positionMs = effectiveState.positionMs,
                            durationMs = effectiveState.durationMs,
                            playing = effectiveState.isPlaying,
                            showRemaining = showRemaining,
                            onToggleRemaining = { showRemaining = !showRemaining },
                            onSeek = { coordinator.seekTo(it) },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(Modifier.height(18.dp))

                        // 主控按钮行（M3E 尺寸层级：48dp / 56dp / 76dp / 56dp / 48dp）
                        val hasQueue = effectiveState.queue.size > 1
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (hasQueue) {
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        coordinator.skipToPrevious()
                                    },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(BrandyIcons.ChevronLeft, contentDescription = "上一首", modifier = Modifier.size(26.dp))
                                }
                            }

                            FilledTonalIconButton(
                                shapes = IconButtonDefaults.shapes(),
                                onClick = {
                                    rewindPulse++
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    coordinator.seekBy(-15_000L)
                                },
                                modifier = Modifier.size(56.dp),
                            ) {
                                ImpulseSeekIcon(
                                    forward = false,
                                    triggerCount = rewindPulse,
                                    modifier = Modifier.size(24.dp),
                                )
                            }

                            // 核心播放/暂停按钮：M3E 形状翻转形变（圆 ↔ 圆角方）+ 顶点形变图标
                            FilledIconToggleButton(
                                checked = effectiveState.isPlaying,
                                onCheckedChange = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    coordinator.togglePlayPause()
                                },
                                shapes = IconButtonDefaults.toggleableShapes(
                                    shape = CircleShape,
                                    pressedShape = RoundedCornerShape(18.dp),
                                    checkedShape = RoundedCornerShape(26.dp),
                                ),
                                colors = IconButtonDefaults.filledIconToggleButtonColors(
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary,
                                    checkedContainerColor = colors.primaryContainer,
                                    checkedContentColor = colors.onPrimaryContainer,
                                ),
                                modifier = Modifier.size(78.dp),
                            ) {
                                if (effectiveState.isBuffering && !effectiveState.isReady) {
                                    LoadingIndicator(
                                        color = if (effectiveState.isPlaying) colors.onPrimaryContainer else colors.onPrimary,
                                        modifier = Modifier.size(34.dp),
                                    )
                                } else {
                                    MorphingPlayPauseIcon(
                                        playing = effectiveState.isPlaying,
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                            }

                            FilledTonalIconButton(
                                shapes = IconButtonDefaults.shapes(),
                                onClick = {
                                    forwardPulse++
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    coordinator.seekBy(15_000L)
                                },
                                modifier = Modifier.size(56.dp),
                            ) {
                                ImpulseSeekIcon(
                                    forward = true,
                                    triggerCount = forwardPulse,
                                    modifier = Modifier.size(24.dp),
                                )
                            }

                            if (hasQueue) {
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        coordinator.skipToNext()
                                    },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(BrandyIcons.ChevronRight, contentDescription = "下一首", modifier = Modifier.size(26.dp))
                                }
                            }
                        }

                        Spacer(Modifier.height(22.dp))

                        // M3E HorizontalFloatingToolbar 辅助功能坞
                        HorizontalFloatingToolbar(
                            expanded = true,
                            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                                toolbarContainerColor = colors.surfaceContainerHigh.copy(alpha = 0.88f),
                                toolbarContentColor = colors.onSurface,
                            ),
                        ) {
                            // 倍速
                            Box {
                                TextButton(
                                    shapes = ButtonDefaults.shapes(),
                                    onClick = { showSpeedMenu = true },
                                ) {
                                    Text(
                                        text = if (effectiveState.speed == 1f) "1.0x" else "%.2gx".format(effectiveState.speed),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { spd ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "${spd}x",
                                                    fontWeight = if (effectiveState.speed == spd) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (effectiveState.speed == spd) colors.primary else colors.onSurface,
                                                )
                                            },
                                            onClick = {
                                                coordinator.setSpeed(spd)
                                                showSpeedMenu = false
                                            },
                                        )
                                    }
                                }
                            }

                            // 循环模式
                            FilledTonalIconToggleButton(
                                checked = effectiveState.repeatMode != MediaRepeatMode.Off,
                                onCheckedChange = { coordinator.cycleRepeatMode() },
                                shapes = IconButtonDefaults.toggleableShapes(),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        BrandyIcons.Refresh,
                                        contentDescription = when (effectiveState.repeatMode) {
                                            MediaRepeatMode.Off -> "顺序播放"
                                            MediaRepeatMode.All -> "列表循环"
                                            MediaRepeatMode.One -> "单曲循环"
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                    if (effectiveState.repeatMode == MediaRepeatMode.One) {
                                        Text(
                                            text = "1",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                        )
                                    }
                                }
                            }

                            // 定时关闭
                            Box {
                                FilledTonalIconToggleButton(
                                    checked = effectiveState.sleepTimerRemainingSec > 0,
                                    onCheckedChange = { showTimerMenu = true },
                                    shapes = IconButtonDefaults.toggleableShapes(),
                                ) {
                                    Icon(BrandyIcons.History, contentDescription = "定时关闭", modifier = Modifier.size(20.dp))
                                }
                                DropdownMenu(expanded = showTimerMenu, onDismissRequest = { showTimerMenu = false }) {
                                    listOf(0 to "关闭定时", 15 to "15 分钟后停止", 30 to "30 分钟后停止", 60 to "60 分钟后停止").forEach { (min, label) ->
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                coordinator.setSleepTimerMinutes(min)
                                                showTimerMenu = false
                                            },
                                        )
                                    }
                                }
                            }

                            // 声学详情 / 歌词切换
                            FilledTonalIconToggleButton(
                                checked = showTechDetails,
                                onCheckedChange = { showTechDetails = it },
                                shapes = IconButtonDefaults.toggleableShapes(),
                            ) {
                                Icon(BrandyIcons.Info, contentDescription = "音频详情", modifier = Modifier.size(20.dp))
                            }

                            // 播放队列
                            if (effectiveState.queue.size > 1) {
                                FilledTonalIconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = { showQueueSheet = true },
                                ) {
                                    Icon(BrandyIcons.ListView, contentDescription = "播放队列", modifier = Modifier.size(20.dp))
                                }
                            }
                        }

                        if (effectiveState.sleepTimerRemainingSec > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "定时关闭：${formatMediaClock(effectiveState.sleepTimerRemainingSec * 1000L)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.primary,
                            )
                        }
                    }
                }
            }
        }

        if (showQueueSheet) {
            FloatingBottomSheet(
                onDismissRequest = { showQueueSheet = false },
                sheetState = rememberFloatingBottomSheetState(),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = handleTopInset, bottom = 16.dp),
                ) {
                    Text(
                        text = "播放队列（${effectiveState.queue.size} 首）",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                    LazyColumn(Modifier.fillMaxWidth().height(320.dp)) {
                        itemsIndexed(effectiveState.queue, key = { _, item -> item.id }) { idx, item ->
                            val active = idx == effectiveState.currentIndex
                            ListItem(
                                content = {
                                    Text(
                                        text = item.title.substringBeforeLast('.').ifBlank { item.title },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        color = if (active) colors.primary else colors.onSurface,
                                    )
                                },
                                supportingContent = if (item.ext.isNotBlank()) {
                                    { Text(item.ext.uppercase(), style = MaterialTheme.typography.labelSmall) }
                                } else null,
                                leadingContent = {
                                    if (active) {
                                        MiniEqualizerBars(
                                            playing = effectiveState.isPlaying,
                                            color = colors.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    } else {
                                        Icon(BrandyIcons.Audio, contentDescription = null, modifier = Modifier.size(20.dp))
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                onClick = {
                                    coordinator.selectQueueIndex(idx)
                                    showQueueSheet = false
                                },
                                modifier = Modifier.clip(MaterialTheme.shapes.medium),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioHeroStage(
    state: MediaPlaybackState,
    extBadge: String,
    showDetails: Boolean,
    onToggleDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val coverScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1.0f else 0.90f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "coverScale",
    )
    val shadowElev by animateDpAsState(
        targetValue = if (state.isPlaying) 24.dp else 8.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "coverShadow",
    )
    val spinTransition = rememberInfiniteTransition(label = "vinylSpin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart),
        label = "vinylDeg",
    )

    val fastEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    AnimatedContent(
        targetState = showDetails,
        transitionSpec = {
            (fadeIn(fastEffects) + scaleIn(initialScale = 0.92f))
                .togetherWith(fadeOut(fastEffects) + scaleOut(targetScale = 0.92f))
        },
        modifier = modifier,
        label = "audioStageFlip",
    ) { detailView ->
        if (detailView) {
            Surface(
                onClick = onToggleDetails,
                shape = RoundedCornerShape(32.dp),
                color = colors.surfaceContainerHigh.copy(alpha = 0.88f),
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "声学与音频信息",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                    )
                    DetailLine("格式 / 编码", state.audioSpec.codec.ifBlank { extBadge.ifBlank { "未知" } })
                    if (state.audioSpec.sampleRateHz > 0) {
                        DetailLine("采样率", "${state.audioSpec.sampleRateHz} Hz")
                    }
                    if (state.audioSpec.bitrateBps > 0) {
                        DetailLine("比特率", "${state.audioSpec.bitrateBps / 1000} kbps")
                    }
                    if (state.audioSpec.channelCount > 0) {
                        DetailLine("声道数", "${state.audioSpec.channelCount} 声道")
                    }
                    if (state.trackAlbum.isNotBlank()) {
                        DetailLine("所属专辑", state.trackAlbum)
                    }
                    DetailLine("播放引擎", "Media3 ExoPlayer + FFmpeg 软解回落")
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "轻触卡片返回封面",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = coverScale
                        scaleY = coverScale
                    },
                contentAlignment = Alignment.Center,
            ) {
                val bmp = state.albumArt
                if (bmp != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .aspectRatio(1f)
                            .shadow(
                                elevation = shadowElev,
                                shape = RoundedCornerShape(32.dp),
                                ambientColor = colors.primary,
                                spotColor = colors.primary,
                            )
                            .clip(RoundedCornerShape(32.dp))
                            .clickable(onClick = onToggleDetails),
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = state.trackTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    // 无内嵌封面时展示 M3E MaterialShapes.Cookie12Sided 有机律动唱片徽章
                    val cookieShape = MaterialShapes.Cookie12Sided.toShape()
                    Box(
                        modifier = Modifier
                            .fillMaxSize(0.88f)
                            .aspectRatio(1f)
                            .graphicsLayer {
                                if (state.isPlaying) rotationZ = spinAngle
                            }
                            .shadow(
                                elevation = shadowElev,
                                shape = cookieShape,
                                ambientColor = colors.primary,
                                spotColor = colors.primary,
                            )
                            .clip(cookieShape)
                            .background(colors.primaryContainer)
                            .clickable(onClick = onToggleDetails),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = colors.surface.copy(alpha = 0.35f),
                            modifier = Modifier.size(92.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = BrandyIcons.Headphones,
                                    contentDescription = null,
                                    tint = colors.onPrimaryContainer,
                                    modifier = Modifier.size(46.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * M3E 律动波浪进度条 + 竖直细条手柄（SliderTokens）：
 * 播放中呈现优雅的流动波浪，暂停或拖动中弹簧平滑收敛为直线，精准拖动手感细腻。
 */
@Composable
private fun WavyAudioScrubber(
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    showRemaining: Boolean,
    onToggleRemaining: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) dragFraction else (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    val displayPosMs = if (dragging) (dragFraction * safeDuration).toLong() else positionMs

    val waveAmplitude by animateFloatAsState(
        targetValue = if (playing && !dragging) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "waveAmp",
    )
    val handleWidth by animateDpAsState(
        targetValue = if (dragging) 2.5.dp else 4.5.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "handleW",
    )
    val handleHeight by animateDpAsState(
        targetValue = if (dragging) 36.dp else 26.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "handleH",
    )

    Column(modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (durationMs > 0L) {
                            val target = ((offset.x / barWidthPx).coerceIn(0f, 1f) * durationMs).toLong()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSeek(target)
                        }
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (durationMs > 0L) {
                                dragging = true
                                dragFraction = (offset.x / barWidthPx).coerceIn(0f, 1f)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            if (dragging) {
                                dragFraction = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                            }
                        },
                        onDragEnd = {
                            if (dragging) {
                                dragging = false
                                onSeek((dragFraction * safeDuration).toLong())
                            }
                        },
                        onDragCancel = { dragging = false },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            LinearWavyProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                color = colors.primary,
                trackColor = colors.secondaryContainer.copy(alpha = 0.72f),
                amplitude = { waveAmplitude },
            )
            // M3E 竖直细条滑块手柄
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val travel = (barWidthPx - handleWidth.toPx()).coerceAtLeast(0f)
                        translationX = travel * fraction
                    }
                    .size(width = handleWidth, height = handleHeight)
                    .clip(CircleShape)
                    .background(colors.primary),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatMediaClock(displayPosMs),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
            )
            val rightText = if (durationMs <= 0L) {
                "--:--"
            } else if (showRemaining) {
                "-${formatMediaClock((durationMs - displayPosMs).coerceAtLeast(0L))}"
            } else {
                formatMediaClock(durationMs)
            }
            Text(
                text = rightText,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onToggleRemaining)
                    .padding(horizontal = 4.dp),
            )
        }
    }
}
