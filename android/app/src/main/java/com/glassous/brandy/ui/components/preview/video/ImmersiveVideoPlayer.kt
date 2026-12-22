package com.glassous.brandy.ui.components.preview.video

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.view.TextureView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glassous.brandy.feature.preview.media.BrandyMediaCoordinator
import com.glassous.brandy.feature.preview.media.MediaPlaybackState
import com.glassous.brandy.feature.preview.media.MediaQueueEntry
import com.glassous.brandy.ui.components.SuppressLiquidGlass
import com.glassous.brandy.ui.components.preview.audio.formatMediaClock
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import kotlinx.coroutines.delay
import kotlin.math.abs

private enum class VideoAspectMode(val label: String) {
    Fit("适应"),
    Fill("填充"),
    Ratio16x9("16:9"),
    Ratio4x3("4:3"),
}

private enum class GestureHudType { None, Seek, Brightness, Volume }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * 影院级沉浸式视频播放器：
 * - 单击显隐 HUD + 自动隐匿 + 系统栏沉浸联动
 * - 左右双击 ±10s 累加动效 / 中央双击播放暂停
 * - 长按任意处 2.0x 瞬时加速浮标，松手无缝复原
 * - 左侧上下滑调节屏幕亮度 / 右侧上下滑调节媒体音量（配动态太阳/声波图标）
 * - 横向全屏任意位置精细滑动进度（中央时间增量胶囊）
 * - 锁屏防误触、横竖屏无重载旋转、多音轨/字幕选择、一键最小化至悬浮小窗
 */
@Composable
internal fun ImmersiveVideoPlayer(
    entry: MediaQueueEntry,
    coordinator: BrandyMediaCoordinator,
    onChromeVisibilityChanged: (Boolean) -> Unit = {},
    onMinimizeToFloat: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

    // 视频渲染期全局暂停液态玻璃 backdrop 采样，确保零 GPU 闪屏
    SuppressLiquidGlass(active = true)

    LaunchedEffect(entry.id) {
        coordinator.playEntry(entry = entry, queue = listOf(entry), autoPlay = true)
    }

    val state by coordinator.state.collectAsStateWithLifecycle()
    val effectiveState = if (state.activeItem?.id == entry.id) state else MediaPlaybackState(
        activeItem = entry,
        isBuffering = true,
        trackTitle = entry.title.substringBeforeLast('.').ifBlank { entry.title },
    )

    var hudVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(VideoAspectMode.Fit) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showTracksSheet by remember { mutableStateOf(false) }

    var longPressBoostActive by remember { mutableStateOf(false) }
    var speedBeforeBoost by remember { mutableFloatStateOf(1f) }

    // 双击快进/快退累加反馈
    var seekBurstDeltaSec by remember { mutableIntStateOf(0) }
    var seekBurstSeq by remember { mutableIntStateOf(0) }
    var centerPlayBurstSeq by remember { mutableIntStateOf(0) }
    var rewindIconSeq by remember { mutableIntStateOf(0) }
    var forwardIconSeq by remember { mutableIntStateOf(0) }

    // 滑动手势 HUD 状态
    var gestureHud by remember { mutableStateOf(GestureHudType.None) }
    var gestureBrightness by remember { mutableFloatStateOf(0.5f) }
    var gestureVolume by remember { mutableFloatStateOf(0.5f) }
    var gestureSeekTargetMs by remember { mutableLongStateOf(0L) }
    var gestureSeekDeltaMs by remember { mutableLongStateOf(0L) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    // 同步顶栏（由 UnifiedPreviewStage 渲染）的显隐：锁屏或 HUD 隐藏时一并隐去
    LaunchedEffect(hudVisible, locked) {
        onChromeVisibilityChanged(hudVisible && !locked)
    }

    // 播放中 3.5 秒自动隐藏控制栏
    LaunchedEffect(hudVisible, effectiveState.isPlaying, locked, showSpeedMenu, showTracksSheet) {
        if (hudVisible && effectiveState.isPlaying && !locked && !showSpeedMenu && !showTracksSheet) {
            delay(3_500L)
            hudVisible = false
        }
    }

    // 双击累加反馈自动消退
    LaunchedEffect(seekBurstSeq) {
        if (seekBurstSeq > 0) {
            delay(850L)
            seekBurstDeltaSec = 0
        }
    }

    // 沉浸式系统栏联动（横屏或 HUD 隐藏时自动隐去状态栏和导航栏）
    DisposableEffect(activity, view, hudVisible, isLandscape) {
        val window = activity?.window
        if (window != null) {
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (!hudVisible || isLandscape) {
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }

    // 退出视频页时恢复系统栏和屏幕方向
    DisposableEffect(activity) {
        onDispose {
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(act.window, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    fun currentVolumeFraction(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (cur.toFloat() / max).coerceIn(0f, 1f)
    }
    fun setVolumeFraction(fraction: Float) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (fraction.coerceIn(0f, 1f) * max).toInt().coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }
    fun currentBrightnessFraction(): Float {
        val attr = activity?.window?.attributes?.screenBrightness ?: -1f
        return if (attr in 0f..1f) attr else 0.5f
    }
    fun setBrightnessFraction(fraction: Float) {
        val win = activity?.window ?: return
        val lp = win.attributes
        lp.screenBrightness = fraction.coerceIn(0.02f, 1f)
        win.attributes = lp
    }

    val targetRatio = when (aspectMode) {
        VideoAspectMode.Fit, VideoAspectMode.Fill -> effectiveState.videoAspectRatio.coerceIn(0.3f, 4f)
        VideoAspectMode.Ratio16x9 -> 16f / 9f
        VideoAspectMode.Ratio4x3 -> 4f / 3f
    }
    val videoFillScale by animateFloatAsState(
        targetValue = if (aspectMode == VideoAspectMode.Fill && containerSize.width > 0 && containerSize.height > 0) {
            val containerRatio = containerSize.width.toFloat() / containerSize.height.toFloat()
            maxOf(containerRatio / targetRatio, targetRatio / containerRatio).coerceIn(1f, 2.5f)
        } else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "videoAspectScale",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it },
        contentAlignment = Alignment.Center,
    ) {
        // 1. 视频渲染表面（TextureView：支持无黑屏移交至应用内悬浮窗 + 平滑缩放）
        var localTexture by remember { mutableStateOf<TextureView?>(null) }
        DisposableEffect(Unit) {
            onDispose {
                localTexture?.let { coordinator.detachVideoSurface(it) }
            }
        }
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    localTexture = tv
                    coordinator.attachVideoSurface(tv)
                }
            },
            update = { tv ->
                if (localTexture !== tv) {
                    localTexture = tv
                }
                coordinator.attachVideoSurface(tv)
            },
            modifier = Modifier
                .aspectRatio(targetRatio)
                .graphicsLayer {
                    scaleX = videoFillScale
                    scaleY = videoFillScale
                },
        )

        // 2. 全屏手势捕获层（单击 / 左右中双击 / 长按 2x / 横滑进度 / 左右竖滑亮度与音量）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(locked, effectiveState.durationMs, effectiveState.speed) {
                    detectTapGestures(
                        onTap = {
                            if (locked) {
                                hudVisible = !hudVisible
                            } else {
                                hudVisible = !hudVisible
                            }
                        },
                        onDoubleTap = { pos ->
                            if (locked) return@detectTapGestures
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val zone = pos.x / w
                            when {
                                zone < 0.34f -> {
                                    coordinator.seekBy(-10_000L)
                                    seekBurstDeltaSec = (if (seekBurstDeltaSec < 0) seekBurstDeltaSec else 0) - 10
                                    seekBurstSeq++
                                    rewindIconSeq++
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                zone > 0.66f -> {
                                    coordinator.seekBy(10_000L)
                                    seekBurstDeltaSec = (if (seekBurstDeltaSec > 0) seekBurstDeltaSec else 0) + 10
                                    seekBurstSeq++
                                    forwardIconSeq++
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                else -> {
                                    coordinator.togglePlayPause()
                                    centerPlayBurstSeq++
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            }
                        },
                        onLongPress = {
                            if (locked) return@detectTapGestures
                            speedBeforeBoost = effectiveState.speed
                            longPressBoostActive = true
                            coordinator.setSpeed(2.0f)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onPress = {
                            tryAwaitRelease()
                            if (longPressBoostActive) {
                                longPressBoostActive = false
                                coordinator.setSpeed(speedBeforeBoost)
                            }
                        },
                    )
                }
                .pointerInput(locked, effectiveState.durationMs) {
                    if (locked) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var mode = GestureHudType.None
                        var accumX = 0f
                        var accumY = 0f
                        var initialSeekPos = effectiveState.positionMs
                        var initialBright = currentBrightnessFraction()
                        var initialVol = currentVolumeFraction()

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (mode == GestureHudType.Seek) {
                                    coordinator.seekTo(gestureSeekTargetMs)
                                }
                                gestureHud = GestureHudType.None
                                break
                            }
                            if (longPressBoostActive) continue
                            val delta = change.positionChange()
                            if (delta == Offset.Zero) continue
                            accumX += delta.x
                            accumY += delta.y

                            if (mode == GestureHudType.None) {
                                val slop = viewConfiguration.touchSlop * 1.4f
                                if (abs(accumX) > slop || abs(accumY) > slop) {
                                    mode = if (abs(accumX) > abs(accumY)) {
                                        initialSeekPos = effectiveState.positionMs
                                        GestureHudType.Seek
                                    } else if (startPos.x < size.width / 2f) {
                                        initialBright = currentBrightnessFraction()
                                        GestureHudType.Brightness
                                    } else {
                                        initialVol = currentVolumeFraction()
                                        GestureHudType.Volume
                                    }
                                    gestureHud = mode
                                }
                            }

                            when (mode) {
                                GestureHudType.Seek -> {
                                    change.consume()
                                    val dur = effectiveState.durationMs.coerceAtLeast(1L)
                                    val spanMs = minOf(dur, 180_000L).toFloat()
                                    val deltaMs = ((accumX / size.width.coerceAtLeast(1)) * spanMs).toLong()
                                    val target = (initialSeekPos + deltaMs).coerceIn(0L, dur)
                                    gestureSeekTargetMs = target
                                    gestureSeekDeltaMs = target - initialSeekPos
                                }
                                GestureHudType.Brightness -> {
                                    change.consume()
                                    val next = (initialBright - accumY / (size.height * 0.65f).coerceAtLeast(1f)).coerceIn(0.02f, 1f)
                                    gestureBrightness = next
                                    setBrightnessFraction(next)
                                }
                                GestureHudType.Volume -> {
                                    change.consume()
                                    val next = (initialVol - accumY / (size.height * 0.65f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    gestureVolume = next
                                    setVolumeFraction(next)
                                }
                                GestureHudType.None -> Unit
                            }
                        }
                    }
                },
        )

        // 3. 缓冲加载指示器（M3E LoadingIndicator）
        AnimatedVisibility(
            visible = effectiveState.isBuffering && effectiveState.error == null,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.56f),
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    LoadingIndicator(color = Color.White, modifier = Modifier.size(38.dp))
                }
            }
        }

        // 4. 长按 2.0x 倍速浮标
        AnimatedVisibility(
            visible = longPressBoostActive,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "2.0x 倍速快进 ▸▸",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
        }

        // 5. 双击 ±10s 累加指示胶囊
        AnimatedVisibility(
            visible = seekBurstDeltaSec != 0,
            enter = fadeIn() + scaleIn(initialScale = 0.86f),
            exit = fadeOut() + scaleOut(targetScale = 0.86f),
            modifier = Modifier
                .align(if (seekBurstDeltaSec < 0) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 36.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.65f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImpulseSeekIcon(
                        forward = seekBurstDeltaSec > 0,
                        triggerCount = seekBurstSeq,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = if (seekBurstDeltaSec > 0) "+${seekBurstDeltaSec}s" else "${seekBurstDeltaSec}s",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
        }

        // 6. 横滑进度 / 竖滑亮度与音量实时 HUD 胶囊
        AnimatedVisibility(
            visible = gestureHud != GestureHudType.None,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleIn(initialScale = 0.9f),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleOut(targetScale = 0.9f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.Black.copy(alpha = 0.72f),
            ) {
                when (gestureHud) {
                    GestureHudType.Seek -> {
                        val deltaSec = gestureSeekDeltaMs / 1000L
                        val sign = if (deltaSec >= 0L) "+" else "-"
                        Column(
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "${formatMediaClock(gestureSeekTargetMs)} / ${formatMediaClock(effectiveState.durationMs)}",
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Text(
                                text = "$sign${abs(deltaSec)} 秒",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.78f),
                            )
                        }
                    }
                    GestureHudType.Brightness -> {
                        GestureLevelPill(
                            level = gestureBrightness,
                            label = "${(gestureBrightness * 100).toInt()}%",
                            icon = { MorphingBrightnessIcon(level = gestureBrightness, tint = Color.White, modifier = Modifier.size(22.dp)) },
                        )
                    }
                    GestureHudType.Volume -> {
                        GestureLevelPill(
                            level = gestureVolume,
                            label = "${(gestureVolume * 100).toInt()}%",
                            icon = {
                                MorphingVolumeIcon(
                                    level = gestureVolume,
                                    muted = gestureVolume <= 0.01f,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                        )
                    }
                    GestureHudType.None -> Unit
                }
            }
        }

        // 7. 锁屏浮标（左侧边缘）
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 16.dp),
        ) {
            Surface(
                onClick = {
                    locked = !locked
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                shape = CircleShape,
                color = if (locked) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.52f),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    MorphingLockIcon(
                        locked = locked,
                        tint = if (locked) MaterialTheme.colorScheme.onPrimary else Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // 8. 顶部信息与底部影院控制栏（仅未锁屏且 HUD 可见时展示）
        AnimatedVisibility(
            visible = hudVisible && !locked,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + slideInVertically { -it / 3 },
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(start = 70.dp, end = 112.dp, top = 12.dp, bottom = 22.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = effectiveState.trackTitle.ifBlank { entry.title },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val badge = effectiveState.videoSpec.badge
                    if (badge.isNotBlank()) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.74f),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = hudVisible && !locked,
            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + slideInVertically { it / 2 },
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                // 断点续播提醒
                if (effectiveState.resumedFromMs > 5_000L && effectiveState.positionMs < effectiveState.resumedFromMs + 8_000L) {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { coordinator.seekTo(0L) },
                    ) {
                        Text(
                            text = "已从 ${formatMediaClock(effectiveState.resumedFromMs)} 续播 · 从头看",
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }

                // 精细视频进度条（带缓冲条与拖拽加粗动效）
                VideoPrecisionScrubber(
                    positionMs = effectiveState.positionMs,
                    bufferedMs = effectiveState.bufferedMs,
                    durationMs = effectiveState.durationMs,
                    onSeek = { coordinator.seekTo(it) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(4.dp))

                // 底部主控与工具行
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            coordinator.togglePlayPause()
                        },
                        modifier = Modifier.size(44.dp),
                    ) {
                        MorphingPlayPauseIcon(
                            playing = effectiveState.isPlaying,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            rewindIconSeq++
                            coordinator.seekBy(-10_000L)
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        ImpulseSeekIcon(forward = false, triggerCount = rewindIconSeq, tint = Color.White, modifier = Modifier.size(20.dp))
                    }

                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            forwardIconSeq++
                            coordinator.seekBy(10_000L)
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        ImpulseSeekIcon(forward = true, triggerCount = forwardIconSeq, tint = Color.White, modifier = Modifier.size(20.dp))
                    }

                    Text(
                        text = "${formatMediaClock(effectiveState.positionMs)} / ${formatMediaClock(effectiveState.durationMs)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.padding(start = 4.dp),
                    )

                    Spacer(Modifier.weight(1f))

                    // 静音
                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = { coordinator.toggleMute() },
                        modifier = Modifier.size(40.dp),
                    ) {
                        MorphingVolumeIcon(
                            level = if (effectiveState.isMuted) 0f else currentVolumeFraction(),
                            muted = effectiveState.isMuted,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    // 倍速切换（数字滚轮 AnimatedContent）
                    Box {
                        Surface(
                            onClick = { showSpeedMenu = true },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                        ) {
                            AnimatedContent(
                                targetState = effectiveState.speed,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "vidSpeedLabel",
                            ) { spd ->
                                Text(
                                    text = if (spd == 1f) "1.0x" else "%.2gx".format(spd),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                        DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                DropdownMenuItem(
                                    text = { Text("${spd}x") },
                                    onClick = {
                                        coordinator.setSpeed(spd)
                                        showSpeedMenu = false
                                    },
                                )
                            }
                        }
                    }

                    // 多音轨 / 字幕
                    if (effectiveState.audioTracks.size > 1 || effectiveState.subtitleTracks.isNotEmpty()) {
                        IconButton(
                            shapes = IconButtonDefaults.shapes(),
                            onClick = { showTracksSheet = true },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(BrandyIcons.FileText, contentDescription = "音轨与字幕", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }

                    // 画面比例
                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            val entries = VideoAspectMode.entries
                            aspectMode = entries[(aspectMode.ordinal + 1) % entries.size]
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        MorphingAspectIcon(
                            filled = aspectMode == VideoAspectMode.Fill,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    // 小窗化快捷按钮
                    if (onMinimizeToFloat != null) {
                        IconButton(
                            shapes = IconButtonDefaults.shapes(),
                            onClick = onMinimizeToFloat,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(BrandyIcons.SouthWest, contentDescription = "收起为小窗", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }

                    // 横竖屏全屏切换
                    IconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            activity?.requestedOrientation = if (isLandscape) {
                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        MorphingFullscreenIcon(
                            fullscreen = isLandscape,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // 错误覆盖提示
        if (effectiveState.error != null) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.78f),
                modifier = Modifier.padding(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(effectiveState.error, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { coordinator.playEntry(entry, listOf(entry), autoPlay = true) },
                    ) {
                        Text("重新加载", color = Color.White)
                    }
                }
            }
        }
    }

    if (showTracksSheet) {
        FloatingBottomSheet(
            onDismissRequest = { showTracksSheet = false },
            sheetState = rememberFloatingBottomSheetState(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = handleTopInset, bottom = 20.dp),
            ) {
                if (effectiveState.audioTracks.isNotEmpty()) {
                    Text("音轨选择", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
                    effectiveState.audioTracks.forEach { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    coordinator.selectAudioTrack(track)
                                    showTracksSheet = false
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(track.label, style = MaterialTheme.typography.bodyMedium)
                            if (track.selected) Icon(BrandyIcons.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (effectiveState.subtitleTracks.isNotEmpty()) {
                    Text("字幕选择", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                coordinator.selectSubtitleTrack(null)
                                showTracksSheet = false
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("关闭字幕", style = MaterialTheme.typography.bodyMedium)
                        if (effectiveState.subtitleTracks.none { it.selected }) {
                            Icon(BrandyIcons.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    effectiveState.subtitleTracks.forEach { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    coordinator.selectSubtitleTrack(track)
                                    showTracksSheet = false
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(track.label, style = MaterialTheme.typography.bodyMedium)
                            if (track.selected) Icon(BrandyIcons.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GestureLevelPill(
    level: Float,
    label: String,
    icon: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Box(
            modifier = Modifier
                .width(108.dp)
                .height(6.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.25f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(level.coerceIn(0f, 1f))
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = Color.White,
            modifier = Modifier.width(36.dp),
        )
    }
}

@Composable
private fun VideoPrecisionScrubber(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) dragFraction else (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    val bufferedFraction = (bufferedMs.toFloat() / safeDuration).coerceIn(0f, 1f)

    val trackHeight by animateDpAsState(
        targetValue = if (dragging) 7.dp else 4.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "vidTrackH",
    )
    val thumbSize by animateDpAsState(
        targetValue = if (dragging) 16.dp else 11.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "vidThumbS",
    )

    Box(
        modifier = modifier
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0L) {
                        val target = ((offset.x / widthPx).coerceIn(0f, 1f) * durationMs).toLong()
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
                            dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        if (dragging) dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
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
        // 背景轨道
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.24f)),
        )
        // 缓冲轨道
        Box(
            modifier = Modifier
                .fillMaxWidth(bufferedFraction)
                .height(trackHeight)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.42f)),
        )
        // 活跃进度轨道
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(trackHeight)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        // 拖拽手柄
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val travel = (widthPx - thumbSize.toPx()).coerceAtLeast(0f)
                    translationX = travel * fraction
                }
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}
