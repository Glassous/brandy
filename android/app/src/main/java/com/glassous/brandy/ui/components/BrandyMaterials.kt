package com.glassous.brandy.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.glescompose.glass.glassSurface

/**
 * Brandy 专属高级材质与微交互原语（构建在 :gles-ui 公共 Backdrop API 之上，零侵入修改 UI 库本身）。
 * 视觉语言严格对标 FloatingBottomSheet、ChatOverlay 与 ProfileQuickCard。
 */

/**
 * 物理弹簧按压微缩 + 触觉反馈，适合卡片、胶囊、表情按钮等高级交互控件。
 */
fun Modifier.brandyTactilePress(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.968f,
    haptic: Boolean = true,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val hapticFeedback = LocalHapticFeedback.current
    LaunchedEffect(pressed) {
        if (pressed && haptic) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = 460f,
        ),
        label = "brandyTactileScale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 镜面高光液态玻璃卡片：斜向镜面渐变描边 + 折射模糊 + 柔和阴影层次。
 * 亮暗色自动校准，LiquidGlass 关闭时优雅降级为高对比度磨砂实色表面。
 */
@Composable
fun BrandySpecularGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    blurRadius: Dp = 18.dp,
    elevation: Dp = 6.dp,
    accentTint: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = LocalPageContentBackdrop.current
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val baseSurface = accentTint ?: if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val tintColor = baseSurface.copy(
        alpha = when {
            !liquidGlassEnabled -> 0.94f
            isDark -> 0.68f
            else -> 0.76f
        },
    )

    // 斜向镜面高光描边（左上亮边缘 → 中间柔和 → 右下微反光）
    val borderBrush = remember(isDark, accentTint) {
        if (isDark) {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.28f),
                    0.45f to Color.White.copy(alpha = 0.08f),
                    0.78f to (accentTint ?: Color.White).copy(alpha = 0.05f),
                    1.0f to Color.White.copy(alpha = 0.16f),
                ),
            )
        } else {
            Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.90f),
                    0.45f to Color(0xFFD8DCE8).copy(alpha = 0.45f),
                    0.82f to Color(0xFFB8C4FF).copy(alpha = 0.16f),
                    1.0f to Color.White.copy(alpha = 0.65f),
                ),
            )
        }
    }

    val sheenBrush = remember(isDark) {
        Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.06f else 0.35f),
                Color.Transparent,
            ),
            center = Offset(120f, -20f),
            radius = 520f,
        )
    }

    val interactionSource = remember { MutableInteractionSource() }
    val clickableModifier = if (onClick != null) {
        Modifier
            .brandyTactilePress(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(clickableModifier)
            .graphicsLayer {
                shadowElevation = if (liquidGlassEnabled) elevation.toPx() else (elevation * 0.6f).toPx()
                this.shape = shape
                clip = true
            }
            .glassSurface(
                backdrop = backdrop,
                shape = { shape },
                tintColor = tintColor,
                blurRadius = blurRadius,
                refractionHeight = 12.dp,
                refractionAmount = 18.dp,
                liquidGlassEnabled = liquidGlassEnabled,
                depthEffect = true,
                chromaticAberration = false,
            )
            .drawBehind {
                drawRect(brush = sheenBrush)
            }
            .border(width = 0.85.dp, brush = borderBrush, shape = shape),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

/**
 * 液态玻璃胶囊筛选标签 / 状态徽章（支持弹簧选中动画）。
 */
@Composable
fun BrandyGlassPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val interactionSource = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.88f else 0.96f)
            isDark -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
            else -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.82f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "pillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "pillFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.45f else 0.35f)
        },
        label = "pillBorder",
    )

    Row(
        modifier = modifier
            .brandyTactilePress(interactionSource, pressedScale = 0.94f)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .border(0.75.dp, borderColor, CircleShape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leading != null) {
            CompositionLocalProvider(LocalContentColor provides fg, content = leading)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
        )
    }
}

/**
 * 悬浮液态玻璃表情回应条（对标 ChatOverlay 长按菜单材质）。
 */
@Composable
fun BrandyReactionBar(
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    emojis: List<String> = listOf("👍", "❤️", "😂", "😮", "🎉", "🔥"),
    selectedEmojis: Set<String> = emptySet(),
) {
    BrandySpecularGlassCard(
        modifier = modifier,
        shape = CircleShape,
        blurRadius = 20.dp,
        elevation = 10.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            emojis.forEach { emoji ->
                val active = emoji in selectedEmojis
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .brandyTactilePress(interaction, pressedScale = 0.86f)
                        .clip(CircleShape)
                        .background(
                            if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                            else Color.Transparent,
                        )
                        .clickable(interactionSource = interaction, indication = null) { onSelect(emoji) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = emoji, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/**
 * 带语义色微光晕与镜面描边的状态横幅（异常登录提醒、加密分享锁、AI 流式状态等）。
 */
@Composable
fun BrandyGlassInfoBanner(
    modifier: Modifier = Modifier,
    tone: Color = MaterialTheme.colorScheme.primary,
    content: @Composable RowScope.() -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(tone.copy(alpha = if (isDark) 0.16f else 0.10f), shape)
            .border(0.75.dp, tone.copy(alpha = if (isDark) 0.36f else 0.24f), shape)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/**
 * AI 流式生成呼吸脉动指示器。
 */
@Composable
fun BrandyStreamingPulseDot(
    color: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "aiPulse")
    val scale by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(720, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "aiPulseScale",
    )
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(720, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "aiPulseAlpha",
    )
    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .graphicsLayer { this.alpha = alpha }
            .background(color, CircleShape),
    )
}

/**
 * 极简柔和骨架微光加载块。
 */
@Composable
fun BrandyShimmerBlock(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val base = if (isDark) Color(0xFF232936) else Color(0xFFE6E9F2)
    val highlight = if (isDark) Color(0xFF31394A) else Color(0xFFF5F7FC)
    val transition = rememberInfiniteTransition(label = "brandyShimmer")
    val progress by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "brandyShimmerShift",
    )
    Box(
        modifier = modifier
            .clip(shape)
            .drawBehind {
                val width = size.width
                val startX = width * progress
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(base, highlight, base),
                        start = Offset(startX, 0f),
                        end = Offset(startX + width * 0.65f, size.height * 0.35f),
                    ),
                )
            },
    )
}

@Composable
fun BrandyGlassCardDivider(modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier
            .height(0.6.dp)
            .width(0.dp),
    )
}
