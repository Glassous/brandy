package com.glassous.brandy.ui.components.preview.video

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun DrawScope.u(v: Float): Float = size.minDimension * (v / 24f)

/**
 * 真正的几何顶点插值 Play ↔ Pause 形变图标：
 * 两块竖条在空间弹簧驱动下连续插值融合为实心圆角播放三角，无交叉淡入闪烁。
 */
@Composable
fun MorphingPlayPauseIcon(
    playing: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val progress by animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "morphPlayPause",
    )
    Canvas(modifier) {
        val t = progress.coerceIn(0f, 1f)
        // 柔和微旋转增强空间衔接感
        val rot = lerp(0f, 90f, t)
        rotate(degrees = rot, pivot = center) {
            // t=0: Play 三角（指向右）；t=1: Pause（顺时针转 90° 后为两根横条，旋转后恰为竖条）
            // 将三角拆成上下两半梯形，分别形变为 Pause 的左右两根圆角条
            val leftHalf = Path().apply {
                val x0 = u(lerp(7.2f, 5.6f, t))
                val y0 = u(lerp(5.2f, 6.4f, t))
                val x1 = u(lerp(18.6f, 18.4f, t))
                val y1 = u(lerp(12.0f, 6.4f, t))
                val x2 = u(lerp(18.6f, 18.4f, t))
                val y2 = u(lerp(12.0f, 10.1f, t))
                val x3 = u(lerp(7.2f, 5.6f, t))
                val y3 = u(lerp(12.0f, 10.1f, t))
                moveTo(x0, y0)
                lineTo(x1, y1)
                lineTo(x2, y2)
                lineTo(x3, y3)
                close()
            }
            val rightHalf = Path().apply {
                val x0 = u(lerp(7.2f, 5.6f, t))
                val y0 = u(lerp(12.0f, 13.9f, t))
                val x1 = u(lerp(18.6f, 18.4f, t))
                val y1 = u(lerp(12.0f, 13.9f, t))
                val x2 = u(lerp(18.6f, 18.4f, t))
                val y2 = u(lerp(12.0f, 17.6f, t))
                val x3 = u(lerp(7.2f, 5.6f, t))
                val y3 = u(lerp(18.8f, 17.6f, t))
                moveTo(x0, y0)
                lineTo(x1, y1)
                lineTo(x2, y2)
                lineTo(x3, y3)
                close()
            }
            drawPath(leftHalf, color = tint)
            drawPath(rightHalf, color = tint)
            // 使用等宽圆角描边消除顶点锐角，让轮廓保持温润饱满
            val roundStroke = Stroke(width = u(1.35f), cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(leftHalf, color = tint, style = roundStroke)
            drawPath(rightHalf, color = tint, style = roundStroke)
        }
    }
}

/**
 * 音量动态图标：根据 [level] (0..1) 与 [muted] 连续生长/收缩 2 道声波圆弧，静音时流畅绘制斜线。
 */
@Composable
fun MorphingVolumeIcon(
    level: Float,
    muted: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val effective = if (muted) 0f else level.coerceIn(0f, 1f)
    val animatedLevel by animateFloatAsState(
        targetValue = effective,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "volLevel",
    )
    val slashProgress by animateFloatAsState(
        targetValue = if (muted || effective <= 0.01f) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "volSlash",
    )
    Canvas(modifier) {
        val stroke = Stroke(width = u(1.85f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val body = Path().apply {
            moveTo(u(4.2f), u(9.4f))
            lineTo(u(7.8f), u(9.4f))
            lineTo(u(12.2f), u(5.6f))
            lineTo(u(12.2f), u(18.4f))
            lineTo(u(7.8f), u(14.6f))
            lineTo(u(4.2f), u(14.6f))
            close()
        }
        drawPath(body, color = tint.copy(alpha = 0.16f))
        drawPath(body, color = tint, style = stroke)

        val wave1 = (animatedLevel / 0.45f).coerceIn(0f, 1f)
        if (wave1 > 0.04f) {
            val sweep = 78f * wave1
            drawArc(
                color = tint.copy(alpha = wave1),
                startAngle = -sweep / 2f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(u(11.6f), u(8.6f)),
                size = Size(u(5.2f), u(6.8f)),
                style = stroke,
            )
        }
        val wave2 = ((animatedLevel - 0.35f) / 0.55f).coerceIn(0f, 1f)
        if (wave2 > 0.04f) {
            val sweep = 86f * wave2
            drawArc(
                color = tint.copy(alpha = wave2),
                startAngle = -sweep / 2f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(u(12.6f), u(6.0f)),
                size = Size(u(7.8f), u(12.0f)),
                style = stroke,
            )
        }
        if (slashProgress > 0.02f) {
            val endX = lerp(4.2f, 19.6f, slashProgress.coerceIn(0f, 1f))
            val endY = lerp(4.2f, 19.6f, slashProgress.coerceIn(0f, 1f))
            drawLine(
                color = tint,
                start = Offset(u(4.2f), u(4.2f)),
                end = Offset(u(endX), u(endY)),
                strokeWidth = u(1.95f),
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 亮度太阳动态图标：光芒长度与中心圆随 [level] 连续伸缩并伴随柔和角度偏转。
 */
@Composable
fun MorphingBrightnessIcon(
    level: Float,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val p by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "brightLevel",
    )
    Canvas(modifier) {
        val stroke = Stroke(width = u(1.8f), cap = StrokeCap.Round)
        val coreRadius = u(lerp(3.2f, 4.4f, p))
        drawCircle(color = tint.copy(alpha = 0.22f * p), radius = coreRadius, center = center)
        drawCircle(color = tint, radius = coreRadius, center = center, style = stroke)

        val inner = coreRadius + u(2.2f)
        val outer = inner + u(lerp(1.0f, 3.0f, p))
        val angleOffset = p * 30f
        for (i in 0 until 8) {
            val rad = ((i * 45f + angleOffset) * PI / 180.0)
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            drawLine(
                color = tint.copy(alpha = 0.45f + 0.55f * p),
                start = Offset(center.x + cosA * inner, center.y + sinA * inner),
                end = Offset(center.x + cosA * outer, center.y + sinA * outer),
                strokeWidth = u(1.75f),
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 全屏进入 ↔ 退出四角折线反转形变图标。
 */
@Composable
fun MorphingFullscreenIcon(
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val p by animateFloatAsState(
        targetValue = if (fullscreen) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "morphFullscreen",
    )
    Canvas(modifier) {
        val stroke = Stroke(width = u(1.85f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val inset = lerp(4.6f, 8.8f, p)
        val arm = lerp(3.8f, -3.8f, p)
        val corners = listOf(
            Pair(inset, inset) to Pair(1f, 1f),
            Pair(24f - inset, inset) to Pair(-1f, 1f),
            Pair(inset, 24f - inset) to Pair(1f, -1f),
            Pair(24f - inset, 24f - inset) to Pair(-1f, -1f),
        )
        corners.forEach { (pt, dir) ->
            val path = Path().apply {
                moveTo(u(pt.first + arm * dir.first), u(pt.second))
                lineTo(u(pt.first), u(pt.second))
                lineTo(u(pt.first), u(pt.second + arm * dir.second))
            }
            drawPath(path, color = tint, style = stroke)
        }
    }
}

/**
 * 锁屏 ↔ 解锁形变图标：锁梁随状态弹簧抬起并轻盈偏转打开。
 */
@Composable
fun MorphingLockIcon(
    locked: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val open by animateFloatAsState(
        targetValue = if (locked) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "morphLock",
    )
    Canvas(modifier) {
        val stroke = Stroke(width = u(1.85f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        // 锁梁
        translate(top = -u(1.7f * open)) {
            rotate(degrees = -18f * open, pivot = Offset(u(15.6f), u(10.6f))) {
                val shackle = Path().apply {
                    moveTo(u(8.4f), u(10.6f - 1.2f * open))
                    lineTo(u(8.4f), u(7.8f))
                    cubicTo(u(8.4f), u(5.2f), u(10.0f), u(3.8f), u(12f), u(3.8f))
                    cubicTo(u(14.0f), u(3.8f), u(15.6f), u(5.2f), u(15.6f), u(7.8f))
                    lineTo(u(15.6f), u(10.6f))
                }
                drawPath(shackle, color = tint, style = stroke)
            }
        }
        // 锁体
        drawRoundRect(
            color = tint.copy(alpha = 0.16f * (1f - open * 0.6f)),
            topLeft = Offset(u(5.2f), u(10.6f)),
            size = Size(u(13.6f), u(9.2f)),
            cornerRadius = CornerRadius(u(2.8f)),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(u(5.2f), u(10.6f)),
            size = Size(u(13.6f), u(9.2f)),
            cornerRadius = CornerRadius(u(2.8f)),
            style = stroke,
        )
        drawCircle(color = tint, radius = u(1.15f), center = Offset(u(12f), u(15.2f)))
    }
}

/**
 * 快进 / 快退冲量旋转图标：每次 [triggerCount] 递增执行一次带回弹的 ±38° 弹性旋冲。
 */
@Composable
fun ImpulseSeekIcon(
    forward: Boolean,
    triggerCount: Int,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val kick = remember { Animatable(0f) }
    val spatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(triggerCount) {
        if (triggerCount > 0) {
            kick.snapTo(if (forward) 38f else -38f)
            kick.animateTo(0f, animationSpec = spatialSpec)
        }
    }
    Canvas(modifier) {
        val stroke = Stroke(width = u(1.85f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        rotate(degrees = kick.value, pivot = center) {
            if (forward) {
                drawArc(
                    color = tint,
                    startAngle = -75f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(u(4.5f), u(4.8f)),
                    size = Size(u(15f), u(15f)),
                    style = stroke,
                )
                val arrow = Path().apply {
                    moveTo(u(13.8f), u(3.2f))
                    lineTo(u(17.2f), u(5.8f))
                    lineTo(u(13.8f), u(8.4f))
                }
                drawPath(arrow, color = tint, style = stroke)
            } else {
                drawArc(
                    color = tint,
                    startAngle = -105f,
                    sweepAngle = -290f,
                    useCenter = false,
                    topLeft = Offset(u(4.5f), u(4.8f)),
                    size = Size(u(15f), u(15f)),
                    style = stroke,
                )
                val arrow = Path().apply {
                    moveTo(u(10.2f), u(3.2f))
                    lineTo(u(6.8f), u(5.8f))
                    lineTo(u(10.2f), u(8.4f))
                }
                drawPath(arrow, color = tint, style = stroke)
            }
        }
    }
}

/**
 * 画面比例自适应 ↔ 填充动态图标。
 */
@Composable
fun MorphingAspectIcon(
    filled: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val p by animateFloatAsState(
        targetValue = if (filled) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "morphAspect",
    )
    Canvas(modifier) {
        val stroke = Stroke(width = u(1.75f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(u(3.6f), u(5.6f)),
            size = Size(u(16.8f), u(12.8f)),
            cornerRadius = CornerRadius(u(2.6f)),
            style = stroke,
        )
        val innerPadX = lerp(6.8f, 5.2f, p)
        val innerPadY = lerp(8.4f, 7.2f, p)
        drawRoundRect(
            color = tint.copy(alpha = 0.25f + 0.3f * p),
            topLeft = Offset(u(innerPadX), u(innerPadY)),
            size = Size(u(24f - innerPadX * 2f), u(24f - innerPadY * 2f)),
            cornerRadius = CornerRadius(u(1.4f)),
        )
    }
}

/**
 * 悬浮胶囊与播放队列中的 3 柱有机律动均衡器动画。
 */
@Composable
fun MiniEqualizerBars(
    playing: Boolean,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val b1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq1",
    )
    val b2 by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(540, easing = LinearEasing), RepeatMode.Reverse),
        label = "eq2",
    )
    val b3 by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(tween(380, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq3",
    )
    val activeAmp by animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "eqActive",
    )
    Canvas(modifier) {
        val barWidth = size.width * 0.22f
        val gap = (size.width - barWidth * 3f) / 2f
        val heights = listOf(b1, b2, b3).map { h ->
            lerp(0.24f, h, activeAmp) * size.height
        }
        heights.forEachIndexed { idx, h ->
            val left = idx * (barWidth + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(left, size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}
