package com.glassous.brandy.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// 1:1 aligned with web/src/index.css LightColorScheme (Indigo #4355B9)
private val LightColors = expressiveLightColorScheme().copy(
    primary = Color(0xFF4355B9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E4FF),
    onPrimaryContainer = Color(0xFF0E1B5E),
    inversePrimary = Color(0xFFB8C4FF),
    secondary = Color(0xFF565E71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E9F8),
    onSecondaryContainer = Color(0xFF171E30),
    tertiary = Color(0xFF6B538C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEDE2FF),
    onTertiaryContainer = Color(0xFF251244),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    background = Color(0xFFF5F6FA),
    onBackground = Color(0xFF171923),
    surface = Color(0xFFF5F6FA),
    onSurface = Color(0xFF171923),
    surfaceVariant = Color(0xFFE4E7F0),
    onSurfaceVariant = Color(0xFF4A4E5C),
    surfaceTint = Color(0xFF4355B9),
    inverseSurface = Color(0xFF2B2E38),
    inverseOnSurface = Color(0xFFF3F4F8),
    outline = Color(0xFF757988),
    outlineVariant = Color(0xFFD8DCE8),
    scrim = Color(0xFF000000),
    surfaceDim = Color(0xFFDDE0EA),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F2F8),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE9ECF4),
    surfaceContainerHighest = Color(0xFFE1E5F0),
)

// 1:1 aligned with web/src/index.css DarkColorScheme
private val DarkColors = darkColorScheme(
    primary = Color(0xFFB8C4FF),
    onPrimary = Color(0xFF10206D),
    primaryContainer = Color(0xFF2B397A),
    onPrimaryContainer = Color(0xFFE0E4FF),
    inversePrimary = Color(0xFF4355B9),
    secondary = Color(0xFFC4C9DD),
    onSecondary = Color(0xFF283041),
    secondaryContainer = Color(0xFF272D3C),
    onSecondaryContainer = Color(0xFFE2E6F5),
    tertiary = Color(0xFFD6BFF7),
    onTertiary = Color(0xFF3A255A),
    tertiaryContainer = Color(0xFF483369),
    onTertiaryContainer = Color(0xFFEDE2FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1117),
    onBackground = Color(0xFFE6E8F0),
    surface = Color(0xFF0E1117),
    onSurface = Color(0xFFE6E8F0),
    surfaceVariant = Color(0xFF2A2F3C),
    onSurfaceVariant = Color(0xFFB3B8C7),
    surfaceTint = Color(0xFFB8C4FF),
    inverseSurface = Color(0xFFE6E8F0),
    inverseOnSurface = Color(0xFF1E222B),
    outline = Color(0xFF8C91A1),
    outlineVariant = Color(0xFF2D3342),
    scrim = Color(0xFF000000),
    surfaceDim = Color(0xFF0E1117),
    surfaceBright = Color(0xFF323846),
    surfaceContainerLowest = Color(0xFF161A23),
    surfaceContainerLow = Color(0xFF1B202B),
    surfaceContainer = Color(0xFF1A1F29),
    surfaceContainerHigh = Color(0xFF232936),
    surfaceContainerHighest = Color(0xFF2C3342),
)

@Immutable
data class BrandyExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val warningBorder: Color,
    val bubbleSelf: Color,
    val bubbleSelfText: Color,
    val bubbleOther: Color,
)

private val LightExtendedColors = BrandyExtendedColors(
    success = Color(0xFF2E7358),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFE4EFE9),
    onSuccessContainer = Color(0xFF24634B),
    warning = Color(0xFFD97706),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFF4E5),
    onWarningContainer = Color(0xFF8A5100),
    warningBorder = Color(0xFFF0C48A),
    bubbleSelf = Color(0xFFE0E4FF),
    bubbleSelfText = Color(0xFF0E1B5E),
    bubbleOther = Color(0xFFFFFFFF),
)

private val DarkExtendedColors = BrandyExtendedColors(
    success = Color(0xFF7AC7A2),
    onSuccess = Color(0xFF0D2B20),
    successContainer = Color(0xFF12261D),
    onSuccessContainer = Color(0xFFA8D8C0),
    warning = Color(0xFFF0A03C),
    onWarning = Color(0xFF2E2115),
    warningContainer = Color(0xFF2E2115),
    onWarningContainer = Color(0xFFFFB95E),
    warningBorder = Color(0xFF6B4A1C),
    bubbleSelf = Color(0xFF2B397A),
    bubbleSelfText = Color(0xFFE0E4FF),
    bubbleOther = Color(0xFF232936),
)

val LocalBrandyExtendedColors = staticCompositionLocalOf { LightExtendedColors }

@Composable
fun BrandyTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkColors else LightColors
    val extended = if (darkTheme) DarkExtendedColors else LightExtendedColors
    androidx.compose.runtime.CompositionLocalProvider(LocalBrandyExtendedColors provides extended) {
        MaterialExpressiveTheme(
            motionScheme = MotionScheme.expressive(),
            colorScheme = colors,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(6.dp),
                small = RoundedCornerShape(10.dp),
                medium = RoundedCornerShape(14.dp),
                large = RoundedCornerShape(20.dp),
                largeIncreased = RoundedCornerShape(24.dp),
                extraLarge = RoundedCornerShape(28.dp),
                extraLargeIncreased = RoundedCornerShape(32.dp),
                extraExtraLarge = RoundedCornerShape(48.dp),
            ),
            content = content,
        )
    }
}
