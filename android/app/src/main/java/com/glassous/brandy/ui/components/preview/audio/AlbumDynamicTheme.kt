package com.glassous.brandy.ui.components.preview.audio

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeExpressive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val FALLBACK_MUSIC_SEEDS = intArrayOf(
    0xFF4355B9.toInt(), // Indigo
    0xFF7B4C9E.toInt(), // Expressive Plum
    0xFF2B6E7D.toInt(), // Deep Teal
    0xFFB3543A.toInt(), // Terracotta
    0xFF3E6D52.toInt(), // Forest Sage
    0xFF8C4A6E.toInt(), // Rose Berry
    0xFF4D618C.toInt(), // Slate Blue
)

internal fun deterministicSeedForTitle(title: String): Int {
    if (title.isBlank()) return FALLBACK_MUSIC_SEEDS[0]
    val idx = abs(title.hashCode()) % FALLBACK_MUSIC_SEEDS.size
    return FALLBACK_MUSIC_SEEDS[idx]
}

/**
 * 基于 Google Material Color Utilities (HCT + M3E 2025 Spec) 将专辑主色转为完整的 M3E [ColorScheme]。
 */
internal fun buildExpressiveAlbumColorScheme(seedArgb: Int, isDark: Boolean): ColorScheme {
    val scheme = SchemeExpressive(
        sourceColorHct = Hct.fromInt(seedArgb),
        isDark = isDark,
        contrastLevel = 0.0,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
    )
    val base = if (isDark) darkColorScheme() else expressiveLightColorScheme()
    return base.copy(
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(scheme.onPrimaryContainer),
        inversePrimary = Color(scheme.inversePrimary),
        secondary = Color(scheme.secondary),
        onSecondary = Color(scheme.onSecondary),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondaryContainer = Color(scheme.onSecondaryContainer),
        tertiary = Color(scheme.tertiary),
        onTertiary = Color(scheme.onTertiary),
        tertiaryContainer = Color(scheme.tertiaryContainer),
        onTertiaryContainer = Color(scheme.onTertiaryContainer),
        background = Color(scheme.background),
        onBackground = Color(scheme.onBackground),
        surface = Color(scheme.surface),
        onSurface = Color(scheme.onSurface),
        surfaceVariant = Color(scheme.surfaceVariant),
        onSurfaceVariant = Color(scheme.onSurfaceVariant),
        surfaceTint = Color(scheme.surfaceTint),
        inverseSurface = Color(scheme.inverseSurface),
        inverseOnSurface = Color(scheme.inverseOnSurface),
        error = Color(scheme.error),
        onError = Color(scheme.onError),
        errorContainer = Color(scheme.errorContainer),
        onErrorContainer = Color(scheme.onErrorContainer),
        outline = Color(scheme.outline),
        outlineVariant = Color(scheme.outlineVariant),
        scrim = Color(scheme.scrim),
        surfaceBright = Color(scheme.surfaceBright),
        surfaceDim = Color(scheme.surfaceDim),
        surfaceContainer = Color(scheme.surfaceContainer),
        surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
        surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        surfaceContainerLow = Color(scheme.surfaceContainerLow),
        surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
    )
}

/**
 * 专辑动态配色主题包装器：切换曲目或加载出封面时，全部视觉角色沿 M3E slowEffectsSpec 平滑过渡。
 */
@Composable
internal fun AlbumDynamicExpressiveTheme(
    seedArgb: Int?,
    fallbackKey: String,
    isDark: Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
    content: @Composable () -> Unit,
) {
    val resolvedSeed = seedArgb ?: remember(fallbackKey) { deterministicSeedForTitle(fallbackKey) }
    val target = remember(resolvedSeed, isDark) { buildExpressiveAlbumColorScheme(resolvedSeed, isDark) }
    val spec = MaterialTheme.motionScheme.slowEffectsSpec<Color>()

    val primary by animateColorAsState(target.primary, spec, label = "albPrimary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "albOnPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "albPrimaryC")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "albOnPrimaryC")
    val secondary by animateColorAsState(target.secondary, spec, label = "albSecondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "albSecondaryC")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "albOnSecondaryC")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "albTertiary")
    val tertiaryContainer by animateColorAsState(target.tertiaryContainer, spec, label = "albTertiaryC")
    val onTertiaryContainer by animateColorAsState(target.onTertiaryContainer, spec, label = "albOnTertiaryC")
    val surface by animateColorAsState(target.surface, spec, label = "albSurface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "albOnSurface")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "albOnSurfaceV")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "albSC")
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "albSCH")
    val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "albSCHH")
    val surfaceContainerLow by animateColorAsState(target.surfaceContainerLow, spec, label = "albSCL")
    val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "albOutlineV")

    val animatedScheme = target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = surface,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        surfaceContainerLow = surfaceContainerLow,
        outlineVariant = outlineVariant,
    )

    MaterialExpressiveTheme(
        colorScheme = animatedScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = MaterialTheme.shapes,
        content = content,
    )
}

/**
 * 专辑动态氛围背景：三层径向光晕在 Canvas 上以极低频率有机漂移，播放时柔和舒展，暂停时收敛静谧。
 */
@Composable
internal fun AlbumAmbientBackdrop(
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val infinite = rememberInfiniteTransition(label = "ambientMesh")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambientPhase",
    )
    val energy by animateFloatAsState(
        targetValue = if (playing) 1f else 0.35f,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "ambientEnergy",
    )

    Box(modifier.fillMaxSize().background(colors.surface)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val drift = 0.08f * energy

            val c1 = Offset(
                x = w * (0.24f + cos(phase) * drift),
                y = h * (0.22f + sin(phase * 0.8f) * drift),
            )
            val c2 = Offset(
                x = w * (0.82f + sin(phase * 0.7f) * drift),
                y = h * (0.38f + cos(phase) * drift),
            )
            val c3 = Offset(
                x = w * (0.48f + cos(phase * 1.1f) * drift),
                y = h * (0.86f + sin(phase * 0.9f) * drift),
            )

            val alphaScale = if (isDark) 0.44f else 0.52f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.primaryContainer.copy(alpha = alphaScale * (0.65f + 0.35f * energy)), Color.Transparent),
                    center = c1,
                    radius = maxOf(w, h) * 0.68f,
                ),
                radius = maxOf(w, h) * 0.68f,
                center = c1,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.tertiaryContainer.copy(alpha = alphaScale * 0.78f * (0.6f + 0.4f * energy)), Color.Transparent),
                    center = c2,
                    radius = maxOf(w, h) * 0.60f,
                ),
                radius = maxOf(w, h) * 0.60f,
                center = c2,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.secondaryContainer.copy(alpha = alphaScale * 0.62f), Color.Transparent),
                    center = c3,
                    radius = maxOf(w, h) * 0.56f,
                ),
                radius = maxOf(w, h) * 0.56f,
                center = c3,
            )
        }
    }
}
