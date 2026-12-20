package com.glassous.brandy.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.*
import com.glassous.brandy.core.realtime.ConnectionState
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.glescompose.glass.glassSurface
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.roundToInt

internal class ChatAnchor(
    val bounds: Rect,
    val touch: Offset,
    val layer: GraphicsLayer,
    val fillBackground: Boolean = true,
)

internal class ChatOverlay {
    var host: LayoutCoordinates? = null
    var visible by mutableStateOf(false)
        private set
    var avatarId by mutableStateOf<String?>(null)
        private set
    var anchor by mutableStateOf<ChatAnchor?>(null)
        private set
    var card by mutableStateOf<(@Composable AnimatedVisibilityScope.() -> Unit)?>(null)
        private set

    fun show(target: ChatAnchor? = null, avatar: String? = null, content: @Composable AnimatedVisibilityScope.() -> Unit) {
        anchor = target
        avatarId = avatar
        card = content
        visible = true
    }

    fun dismiss() {
        visible = false
        avatarId = null
    }

    fun release() {
        if (!visible) {
            card = null
            anchor = null
        }
    }
}

internal val LocalChatOverlay = staticCompositionLocalOf<ChatOverlay> { error("Missing ChatOverlayHost") }

// Observe the down event without taking over scrolling, ripple or long-press semantics.
@Composable
internal fun Modifier.chatPress(
    onClick: () -> Unit,
    onHold: (ChatAnchor) -> Unit,
    liftBackground: Boolean = true,
): Modifier {
    val layer = rememberGraphicsLayer()
    val overlay = LocalChatOverlay.current
    var source by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var down by remember { mutableStateOf<Offset?>(null) }
    return this.onGloballyPositioned { source = it }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            // Keep the original slot hidden until the exit transition finishes and release() clears anchor.
            if (overlay.anchor?.layer !== layer) drawLayer(layer)
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
            }
        }
        .combinedClickable(onClick = onClick, onLongClick = {
            val parent = overlay.host ?: return@combinedClickable
            val child = source ?: return@combinedClickable
            if (!parent.isAttached || !child.isAttached || layer.isReleased) return@combinedClickable
            val position = parent.localPositionOf(child, Offset.Zero)
            val bounds = Rect(position, layer.size.toSize())
            onHold(
                ChatAnchor(
                    bounds = bounds,
                    touch = down?.let { parent.localPositionOf(child, it) } ?: bounds.center,
                    layer = layer,
                    fillBackground = liftBackground,
                ),
            )
        })
}

@Composable
internal fun Modifier.chatBlur(active: Boolean): Modifier {
    val enabled = LocalLiquidGlassEnabled.current
    val progress = animateFloatAsState(if (active) 1f else 0f, tween(175), label = "chatBlur")
    return graphicsLayer {
        val radius = 9.dp.toPx() * progress.value
        renderEffect = if (enabled && radius > 0.1f) BlurEffect(radius, radius, TileMode.Clamp) else null
    }
}

// Keep the dock and the pager behind the same input shield as the conversation list.
@Composable
internal fun ChatOverlayHost(content: @Composable () -> Unit) {
    val overlay = remember { ChatOverlay() }
    val backdrop = rememberLayerBackdrop()
    val transition = updateTransition(overlay.visible, label = "chatFocus")

    CompositionLocalProvider(LocalChatOverlay provides overlay) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { overlay.host = it }) {
            // Record unblurred content inside chatBlur so liquid-glass cards refract crisp edges.
            Box(
                Modifier
                    .fillMaxSize()
                    .chatBlur(overlay.visible)
                    .layerBackdrop(backdrop)
                    .background(MaterialTheme.colorScheme.background),
            ) {
                content()
            }
            BackHandler(overlay.visible, overlay::dismiss)
            transition.AnimatedVisibility(
                visible = { it },
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                modifier = Modifier.fillMaxSize(),
            ) {
                val visibilityTransition = this@AnimatedVisibility.transition
                val scrimProgress by visibilityTransition.animateFloat(
                    transitionSpec = { tween(if (targetState == EnterExitState.Visible) 160 else 140) },
                    label = "chatOverlayScrim",
                ) { if (it == EnterExitState.Visible) 1f else 0f }
                val liftProgress by visibilityTransition.animateFloat(
                    transitionSpec = { tween(if (targetState == EnterExitState.Visible) 165 else 140) },
                    label = "chatOverlayLift",
                ) { if (it == EnterExitState.Visible) 1f else 0f }
                val cardProgress by visibilityTransition.animateFloat(
                    transitionSpec = {
                        if (targetState == EnterExitState.Visible) spring(dampingRatio = 0.72f, stiffness = 420f)
                        else tween(durationMillis = 140)
                    },
                    label = "chatOverlayCard",
                ) { if (it == EnterExitState.Visible) 1f else 0f }

                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer { alpha = scrimProgress }
                            .background(Color.Black.copy(alpha = 0.21f))
                            .clickable(
                                remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = "关闭",
                                onClick = overlay::dismiss,
                            ),
                    )
                    FocusLayout(
                        overlay = overlay,
                        backdrop = backdrop,
                        liftProgress = { liftProgress },
                        cardProgress = { cardProgress },
                    )
                }
            }
        }
    }
    LaunchedEffect(transition.currentState, transition.isRunning, overlay.visible) {
        if (!overlay.visible && !transition.isRunning && !transition.currentState) overlay.release()
    }
}

// The source and the menu are placed by one parent, in physical pixels. A requiredSize
// under the full-screen transition constraints would center the source before applying offsets.
@Composable
private fun AnimatedVisibilityScope.FocusLayout(
    overlay: ChatOverlay,
    backdrop: Backdrop,
    liftProgress: () -> Float,
    cardProgress: () -> Float,
) {
    val scope = this
    val target = overlay.anchor
    val insets = WindowInsets.safeDrawing
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val glassBase = if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val glassTint = glassBase.copy(alpha = if (isDark) 0.72f else 0.78f)
    val outlineColor = MaterialTheme.colorScheme.outlineVariant.copy(
        alpha = if (isDark) 0.46f else 0.32f,
    )
    val menuShape = RoundedCornerShape(if (target == null) 30.dp else 23.dp)

    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            if (target != null) {
                Box(
                    Modifier
                        .graphicsLayer {
                            val lift = liftProgress()
                            scaleX = 1f + .018f * lift
                            scaleY = scaleX
                            translationY = -3.dp.toPx() * lift
                            if (target.fillBackground) {
                                shadowElevation = 9.dp.toPx() * lift
                                shape = RoundedCornerShape(16.dp)
                                clip = true
                            }
                        }
                        .then(
                            if (target.fillBackground) Modifier.background(MaterialTheme.colorScheme.surface)
                            else Modifier,
                        )
                        .drawWithContent {
                            drawContent()
                            if (!target.layer.isReleased) drawLayer(target.layer)
                        },
                )
            }
            Box(
                modifier = Modifier
                    .width(if (target == null) 342.dp else 212.dp)
                    .graphicsLayer {
                        val raw = cardProgress()
                        val clamped = raw.coerceIn(0f, 1f)
                        val s = (0.90f + 0.10f * raw).coerceAtLeast(0.5f)
                        scaleX = s
                        scaleY = s
                        alpha = (clamped * 1.6f).coerceIn(0f, 1f)
                        shadowElevation = 18.dp.toPx() * clamped
                        shape = menuShape
                        clip = true
                    }
                    .glassSurface(
                        backdrop = backdrop,
                        shape = { menuShape },
                        tintColor = glassTint,
                        blurRadius = 22.dp,
                        refractionHeight = 14.dp,
                        refractionAmount = 22.dp,
                        liquidGlassEnabled = liquidGlassEnabled,
                        depthEffect = true,
                        chromaticAberration = false,
                    )
                    .border(0.75.dp, outlineColor, menuShape),
            ) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                        overlay.card?.invoke(scope)
                    }
                }
            }
        },
    ) { children, limits ->
        val w = limits.maxWidth
        val h = limits.maxHeight
        val gap = 12.dp.roundToPx()
        val left = insets.getLeft(this, layoutDirection) + gap
        val top = insets.getTop(this) + gap
        val right = (w - insets.getRight(this, layoutDirection) - gap).coerceAtLeast(left)
        val bottom = (h - insets.getBottom(this) - gap).coerceAtLeast(top)
        val rect = target?.bounds
        val source = if (rect == null) null else children.first().measure(
            Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()))
        val above = (rect?.top?.roundToInt() ?: 0) - top - gap
        val below = bottom - (rect?.bottom?.roundToInt() ?: 0) - gap
        val space = maxOf(above, below)
        val maxHeight = if (rect != null && space >= 144.dp.roundToPx()) minOf(space, bottom - top) else bottom - top
        val menu = children.last().measure(Constraints(maxWidth = right - left, maxHeight = maxHeight))
        layout(w, h) {
            if (target == null || rect == null) {
                menu.place((left + right - menu.width) / 2, (top + bottom - menu.height) / 2)
            } else {
                source?.place(rect.left.roundToInt(), rect.top.roundToInt())
                val x = target.touch.x.roundToInt() - menu.width / 2
                val y = when {
                    below >= menu.height -> rect.bottom.roundToInt() + gap
                    above >= menu.height -> rect.top.roundToInt() - gap - menu.height
                    target.touch.y < (top + bottom) / 2 -> target.touch.y.roundToInt() + gap
                    else -> target.touch.y.roundToInt() - menu.height - gap
                }
                menu.place(x.coerceIn(left, right - menu.width), y.coerceIn(top, bottom - menu.height))
            }
        }
    }
}

@Composable
internal fun ChatHeaderGlass(height: Dp) {
    val tint = MaterialTheme.colorScheme.background
    val mask = remember { Brush.verticalGradient(0f to Color.Black, .35f to Color.Black.copy(.88f), 1f to Color.Transparent) }
    Box(Modifier.fillMaxWidth().height(height)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
        }
        .glassSurface(LocalPageContentBackdrop.current, { RoundedCornerShape(0.dp) },
            tint.copy(alpha = .36f), blurRadius = 9.dp, refractionHeight = 3.dp,
            refractionAmount = 4.dp, depthEffect = false))
}

@Composable
internal fun BoxScope.ConnectionIndicator(connection: ConnectionState, top: Dp, showOffline: Boolean = false, alignment: Alignment = Alignment.TopCenter) {
    val loading = connection == ConnectionState.Connecting || connection == ConnectionState.Reconnecting
    AnimatedVisibility(
        visible = loading || (showOffline && connection == ConnectionState.Disconnected),
        modifier = Modifier.align(alignment).padding(top = top, end = if (alignment == Alignment.TopEnd) 16.dp else 0.dp),
        enter = fadeIn() + scaleIn(initialScale = .78f), exit = fadeOut() + scaleOut(targetScale = .8f),
    ) {
        Surface(shape = RoundedCornerShape(24.dp), shadowElevation = 3.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            if (connection == ConnectionState.Disconnected) {
                Text("未连接", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall)
            } else {
                LoadingIndicator(Modifier.padding(4.dp).size(28.dp))
            }
        }
    }
}
