package com.glassous.brandy.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf

/**
 * Reference-counted guard that temporarily disables all liquid glass effects app-wide
 * (for example while a WebView preview is visible, avoiding Backdrop GPU flicker).
 */
@Stable
internal class LiquidGlassGuard(
    private val acquire: () -> Unit,
    private val release: () -> Unit,
) {
    fun enter() = acquire()
    fun exit() = release()
}

internal val LocalLiquidGlassGuard = compositionLocalOf<LiquidGlassGuard?> { null }

@Composable
internal fun SuppressLiquidGlass(active: Boolean = true) {
    val guard = LocalLiquidGlassGuard.current ?: return
    DisposableEffect(guard, active) {
        if (active) guard.enter()
        onDispose {
            if (active) guard.exit()
        }
    }
}
