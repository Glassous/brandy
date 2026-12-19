package com.glassous.brandy.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import kotlin.math.roundToInt

internal class ChatAnchor(val bounds: Rect, val touch: Offset, val layer: GraphicsLayer)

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
internal fun Modifier.chatPress(onClick: () -> Unit, onHold: (ChatAnchor) -> Unit): Modifier {
    val layer = rememberGraphicsLayer()
    val overlay = LocalChatOverlay.current
    var source by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var down by remember { mutableStateOf<Offset?>(null) }
    return this.onGloballyPositioned { source = it }
        .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            if (overlay.anchor?.layer !== layer || !overlay.visible) drawLayer(layer)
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
            onHold(ChatAnchor(bounds, down?.let { parent.localPositionOf(child, it) } ?: bounds.center, layer))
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
    val transition = androidx.compose.animation.core.updateTransition(overlay.visible, label = "chatFocus")
    CompositionLocalProvider(LocalChatOverlay provides overlay) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { overlay.host = it }) {
            Box(Modifier.fillMaxSize().chatBlur(overlay.visible)) { content() }
            BackHandler(overlay.visible, overlay::dismiss)
            transition.AnimatedVisibility(
                visible = { it }, enter = fadeIn(tween(160)), exit = fadeOut(tween(145)),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.21f))
                        .clickable(remember { MutableInteractionSource() }, indication = null,
                            onClickLabel = "关闭", onClick = overlay::dismiss))
                    FocusLayout(overlay)
                }
            }
        }
    }
    LaunchedEffect(transition.currentState, transition.isRunning, overlay.visible) {
        if (!transition.isRunning && !transition.currentState) overlay.release()
    }
}

// The source and the menu are placed by one parent, in physical pixels. A requiredSize
// under the full-screen transition constraints would center the source before applying offsets.
@Composable
private fun AnimatedVisibilityScope.FocusLayout(overlay: ChatOverlay) {
    val scope = this
    val target = overlay.anchor
    val insets = WindowInsets.safeDrawing
    val lift by animateEnterScale()
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            if (target != null) {
                Box(Modifier.graphicsLayer {
                    scaleX = 1f + .018f * lift
                    scaleY = scaleX
                    translationY = -3.dp.toPx() * lift
                    shadowElevation = 9.dp.toPx() * lift
                    shape = RoundedCornerShape(16.dp)
                    clip = true
                }.background(MaterialTheme.colorScheme.surface)
                    .drawWithContent {
                        drawContent()
                        if (!target.layer.isReleased) drawLayer(target.layer)
                    })
            }
            Surface(
                modifier = Modifier.width(if (target == null) 342.dp else 212.dp)
                    .animateEnterExit(enter = scaleIn(initialScale = .92f), exit = scaleOut(targetScale = .96f)),
                shape = RoundedCornerShape(if (target == null) 30.dp else 23.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 12.dp,
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                    overlay.card?.invoke(scope)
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
private fun AnimatedVisibilityScope.animateEnterScale() = transition.animateFloat(
    transitionSpec = { tween(165) }, label = "lift",
) { if (it == EnterExitState.Visible) 1f else 0f }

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
