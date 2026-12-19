package com.glassous.brandy.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColors = expressiveLightColorScheme().copy(
    primary = Color(0xFF1F6F5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8EFE1),
    onPrimaryContainer = Color(0xFF002116),
    secondary = Color(0xFF4D635C),
    secondaryContainer = Color(0xFFCFE9DF),
    onSecondaryContainer = Color(0xFF092017),
    tertiary = Color(0xFF3F6375),
    tertiaryContainer = Color(0xFFC4E7FC),
    background = Color(0xFFF7FAF8),
    onBackground = Color(0xFF191C1B),
    surface = Color(0xFFF7FAF8),
    onSurface = Color(0xFF191C1B),
    surfaceVariant = Color(0xFFDCE5E0),
    onSurfaceVariant = Color(0xFF404944),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5F2),
    surfaceContainer = Color(0xFFEBEFEB),
    surfaceContainerHigh = Color(0xFFE5EAE6),
    surfaceContainerHighest = Color(0xFFDFE4E0),
    outline = Color(0xFF707974),
    outlineVariant = Color(0xFFC0C9C3),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8DD5C0),
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF0B5142),
    onPrimaryContainer = Color(0xFFC8EFE1),
    secondary = Color(0xFFB4CCC2),
    secondaryContainer = Color(0xFF354A44),
    onSecondaryContainer = Color(0xFFCFE9DF),
    tertiary = Color(0xFFA7CBDF),
    tertiaryContainer = Color(0xFF264B5C),
    background = Color(0xFF111412),
    onBackground = Color(0xFFE0E4E1),
    surface = Color(0xFF111412),
    onSurface = Color(0xFFE0E4E1),
    surfaceVariant = Color(0xFF404944),
    onSurfaceVariant = Color(0xFFBFC9C2),
    surfaceContainerLowest = Color(0xFF0B0F0D),
    surfaceContainerLow = Color(0xFF191D1B),
    surfaceContainer = Color(0xFF1D211F),
    surfaceContainerHigh = Color(0xFF272B29),
    surfaceContainerHighest = Color(0xFF323634),
    outline = Color(0xFF89938D),
    outlineVariant = Color(0xFF404944),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun BrandyTheme(darkTheme: Boolean = isSystemInDarkTheme(), dynamicColor: Boolean = true, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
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
