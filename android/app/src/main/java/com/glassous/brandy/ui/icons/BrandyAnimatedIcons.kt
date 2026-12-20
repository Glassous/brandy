package com.glassous.brandy.ui.icons

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer

private val NavSpring = spring<Float>(dampingRatio = 0.54f, stiffness = 420f)
private val CrispTween = tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing)

private fun DrawScope.px(v: Float): Float = size.minDimension * (v / 24f)
private fun DrawScope.strokeStyle(width: Float = 1.85f): Stroke = Stroke(
    width = px(width),
    cap = StrokeCap.Round,
    join = StrokeJoin.Round,
)

@Composable
fun AnimatedChatNavIcon(
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val p by animateFloatAsState(if (selected) 1f else 0f, NavSpring, label = "navChat")
    Canvas(modifier) {
        val pop = 1f + 0.08f * p * (1f - (p - 0.5f).coerceAtLeast(0f) * 1.4f)
        val tilt = -5f * (1f - p) * p * 4f
        scale(scale = pop, pivot = center) {
            rotate(degrees = tilt, pivot = center) {
                val bubble = Path().apply {
                    moveTo(px(6.6f), px(17.8f))
                    lineTo(px(4.2f), px(19.8f))
                    cubicTo(px(3.7f), px(20.2f), px(3.2f), px(19.8f), px(3.2f), px(19.2f))
                    lineTo(px(3.2f), px(8.2f))
                    quadraticTo(px(3.2f), px(4.6f), px(6.8f), px(4.6f))
                    lineTo(px(17.2f), px(4.6f))
                    quadraticTo(px(20.8f), px(4.6f), px(20.8f), px(8.2f))
                    lineTo(px(20.8f), px(14.2f))
                    quadraticTo(px(20.8f), px(17.8f), px(17.2f), px(17.8f))
                    close()
                }
                if (p > 0.02f) {
                    drawPath(bubble, color = color.copy(alpha = 0.2f * p))
                }
                drawPath(bubble, color = color, style = strokeStyle())
                val dotOffset = px(1.1f) * p
                drawLine(
                    color = color,
                    start = Offset(px(8.2f), px(10f)),
                    end = Offset(px(15.8f - 0.6f * p), px(10f)),
                    strokeWidth = px(1.8f),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = color,
                    start = Offset(px(8.2f), px(13.3f)),
                    end = Offset(px(12.2f) + dotOffset, px(13.3f)),
                    strokeWidth = px(1.8f),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
fun AnimatedContactsNavIcon(
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val p by animateFloatAsState(if (selected) 1f else 0f, NavSpring, label = "navContacts")
    Canvas(modifier) {
        val shift = px(0.9f) * p
        translate(left = -shift * 0.45f) {
            if (p > 0.02f) {
                drawCircle(color.copy(alpha = 0.2f * p), radius = px(3.2f), center = Offset(px(9.5f), px(8.8f)))
            }
            drawCircle(color, radius = px(3.2f), center = Offset(px(9.5f), px(8.8f)), style = strokeStyle())
            val shoulders = Path().apply {
                moveTo(px(3.8f), px(19f))
                cubicTo(px(3.8f), px(15.7f), px(6.3f), px(13.8f), px(9.5f), px(13.8f))
                cubicTo(px(12.7f), px(13.8f), px(15.2f), px(15.7f), px(15.2f), px(19f))
            }
            drawPath(shoulders, color = color, style = strokeStyle())
        }
        translate(left = shift) {
            val sideHead = Path().apply {
                moveTo(px(15.6f), px(6.5f))
                cubicTo(px(17.2f), px(6.8f), px(18.2f), px(8f), px(18.2f), px(9.4f))
                cubicTo(px(18.2f), px(10.8f), px(17.2f), px(11.9f), px(15.6f), px(12.2f))
            }
            val sideBody = Path().apply {
                moveTo(px(17.1f), px(14.3f))
                cubicTo(px(18.9f), px(14.9f), px(20.1f), px(16.5f), px(20.1f), px(18.7f))
            }
            drawPath(sideHead, color = color.copy(alpha = 0.72f + 0.28f * p), style = strokeStyle(1.75f))
            drawPath(sideBody, color = color.copy(alpha = 0.72f + 0.28f * p), style = strokeStyle(1.75f))
        }
    }
}

@Composable
fun AnimatedCloudNavIcon(
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val p by animateFloatAsState(if (selected) 1f else 0f, NavSpring, label = "navCloud")
    Canvas(modifier) {
        val liftY = -px(1.0f) * p
        translate(top = liftY) {
            val cloud = Path().apply {
                moveTo(px(7.2f), px(18.4f))
                lineTo(px(17.1f), px(18.4f))
                cubicTo(px(19.5f), px(18.4f), px(21.2f), px(16.7f), px(21.2f), px(14.4f))
                cubicTo(px(21.2f), px(12.2f), px(19.6f), px(10.6f), px(17.5f), px(10.4f))
                cubicTo(px(16.9f), px(7.1f), px(14.1f), px(5.1f), px(11.1f), px(5.5f))
                cubicTo(px(8.5f), px(5.8f), px(6.5f), px(7.8f), px(6.1f), px(10.3f))
                cubicTo(px(4.2f), px(10.6f), px(2.8f), px(12.3f), px(2.8f), px(14.3f))
                cubicTo(px(2.8f), px(16.6f), px(4.7f), px(18.4f), px(7.2f), px(18.4f))
                close()
            }
            if (p > 0.02f) {
                drawPath(cloud, color = color.copy(alpha = 0.2f * p))
            }
            drawPath(cloud, color = color, style = strokeStyle())
            if (p > 0.05f) {
                val arrowAlpha = p.coerceIn(0f, 1f)
                val rise = px(1.5f) * (1f - p)
                drawLine(
                    color = color.copy(alpha = arrowAlpha),
                    start = Offset(px(12f), px(15.6f) + rise),
                    end = Offset(px(12f), px(10.8f) + rise),
                    strokeWidth = px(1.65f),
                    cap = StrokeCap.Round,
                )
                val chevron = Path().apply {
                    moveTo(px(9.8f), px(12.8f) + rise)
                    lineTo(px(12f), px(10.6f) + rise)
                    lineTo(px(14.2f), px(12.8f) + rise)
                }
                drawPath(chevron, color = color.copy(alpha = arrowAlpha), style = strokeStyle(1.65f))
            }
        }
    }
}

@Composable
fun AnimatedTransferNavIcon(
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val p by animateFloatAsState(if (selected) 1f else 0f, NavSpring, label = "navTransfer")
    Canvas(modifier) {
        val slide = px(1.5f) * p
        translate(left = slide) {
            drawLine(color, Offset(px(4.5f), px(8.6f)), Offset(px(18.4f), px(8.6f)), px(1.85f), StrokeCap.Round)
            val topHead = Path().apply {
                moveTo(px(14.8f), px(5.1f))
                lineTo(px(18.6f), px(8.6f))
                lineTo(px(14.8f), px(12.1f))
            }
            drawPath(topHead, color = color, style = strokeStyle())
        }
        translate(left = -slide) {
            drawLine(color, Offset(px(19.5f), px(15.6f)), Offset(px(5.6f), px(15.6f)), px(1.85f), StrokeCap.Round)
            val bottomHead = Path().apply {
                moveTo(px(9.2f), px(12.1f))
                lineTo(px(5.4f), px(15.6f))
                lineTo(px(9.2f), px(19.1f))
            }
            drawPath(bottomHead, color = color, style = strokeStyle())
        }
    }
}

@Composable
fun AnimatedProfileNavIcon(
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val p by animateFloatAsState(if (selected) 1f else 0f, NavSpring, label = "navProfile")
    Canvas(modifier) {
        val headY = px(8.5f) - px(0.55f) * p
        if (p > 0.02f) {
            drawCircle(color.copy(alpha = 0.2f * p), radius = px(3.6f), center = Offset(px(12f), headY))
        }
        drawCircle(color, radius = px(3.6f), center = Offset(px(12f), headY), style = strokeStyle())
        val body = Path().apply {
            moveTo(px(5.2f), px(19.2f))
            cubicTo(px(5.6f), px(15.6f), px(8.3f), px(14f), px(12f), px(14f))
            cubicTo(px(15.7f), px(14f), px(18.4f), px(15.6f), px(18.8f), px(19.2f))
        }
        if (p > 0.02f) {
            val fillBody = Path().apply {
                addPath(body)
                close()
            }
            drawPath(fillBody, color = color.copy(alpha = 0.16f * p))
        }
        drawPath(body, color = color, style = strokeStyle())
    }
}

@Composable
fun AnimatedActionPlusIcon(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    tint: Color = LocalContentColor.current,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "plusRotate",
    )
    Icon(
        imageVector = BrandyIcons.Add,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.graphicsLayer { rotationZ = rotation },
    )
}

@Composable
fun AnimatedSearchCloseIcon(
    searching: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    AnimatedContent(
        targetState = searching,
        transitionSpec = {
            (fadeIn(CrispTween) + scaleIn(initialScale = 0.72f, animationSpec = NavSpring))
                .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.72f))
        },
        label = "searchCloseMorph",
    ) { active ->
        Icon(
            imageVector = if (active) BrandyIcons.Close else BrandyIcons.Search,
            contentDescription = if (active) "关闭搜索" else "搜索当前文件夹",
            tint = tint,
            modifier = modifier,
        )
    }
}

@Composable
fun AnimatedGridListIcon(
    grid: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    AnimatedContent(
        targetState = grid,
        transitionSpec = {
            (fadeIn(CrispTween) + scaleIn(initialScale = 0.76f, animationSpec = NavSpring))
                .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.76f))
        },
        label = "gridListMorph",
    ) { isGrid ->
        Icon(
            imageVector = if (isGrid) BrandyIcons.ListView else BrandyIcons.GridView,
            contentDescription = if (isGrid) "列表视图" else "网格视图",
            tint = tint,
            modifier = modifier,
        )
    }
}

@Composable
fun AnimatedPlayPauseIcon(
    playing: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    AnimatedContent(
        targetState = playing,
        transitionSpec = {
            (fadeIn(CrispTween) + scaleIn(initialScale = 0.72f, animationSpec = NavSpring))
                .togetherWith(fadeOut(tween(110)) + scaleOut(targetScale = 0.72f))
        },
        label = "playPauseMorph",
    ) { isPlaying ->
        Icon(
            imageVector = if (isPlaying) BrandyIcons.Pause else BrandyIcons.Play,
            contentDescription = if (isPlaying) "暂停" else "播放",
            tint = tint,
            modifier = modifier,
        )
    }
}

@Composable
fun AnimatedTorchIcon(
    on: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val scale by animateFloatAsState(
        targetValue = if (on) 1.08f else 1f,
        animationSpec = NavSpring,
        label = "torchScale",
    )
    AnimatedContent(
        targetState = on,
        transitionSpec = {
            (fadeIn(CrispTween) + scaleIn(initialScale = 0.76f, animationSpec = NavSpring))
                .togetherWith(fadeOut(tween(110)) + scaleOut(targetScale = 0.76f))
        },
        modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        label = "torchMorph",
    ) { isOn ->
        Icon(
            imageVector = if (isOn) BrandyIcons.FlashOn else BrandyIcons.FlashOff,
            contentDescription = if (isOn) "关闭手电筒" else "打开手电筒",
            tint = tint,
            modifier = modifier,
        )
    }
}

@Composable
fun AnimatedEmptyInboxIcon(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val infinite = rememberInfiniteTransition(label = "emptyInboxFloat")
    val offsetY by infinite.animateFloat(
        initialValue = -2f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "emptyInboxY",
    )
    Canvas(modifier.graphicsLayer { translationY = offsetY * density }) {
        val tray = Path().apply {
            moveTo(px(5.6f), px(5.2f))
            lineTo(px(18.4f), px(5.2f))
            lineTo(px(20.2f), px(13.2f))
            lineTo(px(20.2f), px(17.2f))
            quadraticTo(px(20.2f), px(19f), px(18.4f), px(19f))
            lineTo(px(5.6f), px(19f))
            quadraticTo(px(3.8f), px(19f), px(3.8f), px(17.2f))
            lineTo(px(3.8f), px(13.2f))
            close()
        }
        drawPath(tray, color = tint.copy(alpha = 0.08f))
        drawPath(tray, color = tint, style = strokeStyle(1.75f))
        val lip = Path().apply {
            moveTo(px(4f), px(13.2f))
            lineTo(px(8.5f), px(13.2f))
            lineTo(px(10f), px(15.6f))
            lineTo(px(14f), px(15.6f))
            lineTo(px(15.5f), px(13.2f))
            lineTo(px(20f), px(13.2f))
        }
        drawPath(lip, color = tint, style = strokeStyle(1.75f))
        drawRoundRect(
            color = tint.copy(alpha = 0.55f),
            topLeft = Offset(px(9f), px(8.8f)),
            size = Size(px(6f), px(1.6f)),
            cornerRadius = CornerRadius(px(0.8f)),
        )
    }
}
