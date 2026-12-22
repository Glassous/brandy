package com.glassous.brandy

import androidx.compose.material3.ButtonDefaults
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glassous.brandy.data.repository.SessionState
import com.glassous.brandy.feature.auth.AuthScreen
import com.glassous.brandy.navigation.MainNavigation
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.PrimaryActionButton
import com.glassous.brandy.ui.components.LiquidGlassGuard
import com.glassous.brandy.ui.components.LocalLiquidGlassGuard
import com.glassous.brandy.ui.components.clearFocusOnTapOutside
import com.glassous.brandy.ui.theme.BrandyTheme
import com.glassous.glescompose.dialog.LiquidGlassDialogHost
import com.glassous.glescompose.dialog.LocalLiquidGlassDialogHost
import com.glassous.glescompose.dialog.rememberLiquidGlassDialogHostState
import com.glassous.glescompose.dock.navigationDockInset
import com.glassous.glescompose.glass.LocalLiquidGlassEnabled
import com.glassous.glescompose.glass.LocalRootBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.sheet.FloatingBottomSheetHost
import com.glassous.glescompose.sheet.LocalFloatingBottomSheetHost
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetHostState

class MainActivity : ComponentActivity() {
    private val pendingQrUuid = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleQrIntent(intent)
        setContent {
            BrandyRoot(
                pendingQrUuid = pendingQrUuid.value,
                onQrUuidConsumed = { pendingQrUuid.value = null },
                onDarkChange = { dark -> applySystemBars(dark) },
            )
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleQrIntent(intent)
    }

    private fun handleQrIntent(intent: android.content.Intent?) {
        val container = (application as BrandyApplication).container
        when (intent?.action) {
            "com.glassous.brandy.OPEN_TRANSFER" -> {
                container.transfer.openPage.value = true
                return
            }
            com.glassous.brandy.feature.preview.media.BrandyMediaNotificationManager.ACTION_RESTORE_PREVIEW -> {
                container.previewSession.requestRestoreFullScreen()
                return
            }
        }
        val data = intent?.data ?: return
        if (data.scheme == "brandy" && data.host == "qr-login") {
            val uuid = data.getQueryParameter("uuid")?.trim()
            if (!uuid.isNullOrBlank()) {
                pendingQrUuid.value = uuid
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as BrandyApplication).container.onForeground()
    }

    override fun onStop() {
        (application as BrandyApplication).container.onBackground()
        super.onStop()
    }

    private fun applySystemBars(dark: Boolean) {
        val style = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = style,
            navigationBarStyle = style,
        )
    }
}

@Composable
private fun BrandyRoot(
    pendingQrUuid: String? = null,
    onQrUuidConsumed: () -> Unit = {},
    onDarkChange: (Boolean) -> Unit,
) {
    val container = (LocalContext.current.applicationContext as BrandyApplication).container
    val themeMode by container.prefs.themeMode.collectAsStateWithLifecycle()
    val liquidGlassEnabled by container.prefs.liquidGlassEnabled.collectAsStateWithLifecycle()
    val glassSuppressedCount = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val glassGuard = remember {
        LiquidGlassGuard(
            acquire = { glassSuppressedCount.intValue++ },
            release = { glassSuppressedCount.intValue = (glassSuppressedCount.intValue - 1).coerceAtLeast(0) },
        )
    }
    val effectiveLiquidGlass = liquidGlassEnabled && glassSuppressedCount.intValue == 0
    val dark = when (themeMode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val sheetHostState = rememberFloatingBottomSheetHostState()
    val dialogHostState = rememberLiquidGlassDialogHostState()
    val rootBackdrop = rememberLayerBackdrop()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = navigationDockInset()

    BrandyTheme(darkTheme = dark) {
        SideEffect { onDarkChange(dark) }
        CompositionLocalProvider(
            LocalLiquidGlassEnabled provides effectiveLiquidGlass,
            LocalLiquidGlassGuard provides glassGuard,
            LocalFloatingBottomSheetHost provides sheetHostState,
            LocalLiquidGlassDialogHost provides dialogHostState,
            LocalTopContentInset provides statusTop,
            LocalBottomContentInset provides bottomInset,
        ) {
            Box(Modifier.fillMaxSize().clearFocusOnTapOutside()) {
                // 根内容录制到 rootBackdrop，供 FloatingBottomSheetHost 采样；HTML/SVG WebView 预览期关闭录制避免爆闪。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (effectiveLiquidGlass) Modifier.layerBackdrop(rootBackdrop) else Modifier),
                ) {
                    val state by container.session.state.collectAsStateWithLifecycle()
                    when (val current = state) {
                        SessionState.Restoring -> SplashScreen("正在恢复登录…")
                        SessionState.LoggedOut -> AuthScreen()
                        is SessionState.Failed -> RestoreFailed(current.message, onRetry = { container.session.restore() }, onLogout = { container.session.logout() })
                        is SessionState.LoggedIn -> MainNavigation(
                            container = container,
                            pendingQrUuid = pendingQrUuid,
                            onQrUuidConsumed = onQrUuidConsumed,
                        )
                    }
                }
                CompositionLocalProvider(LocalRootBackdrop provides if (effectiveLiquidGlass) rootBackdrop else null) {
                    FloatingBottomSheetHost(
                        hostState = sheetHostState,
                        modifier = Modifier.fillMaxSize(),
                    )
                    LiquidGlassDialogHost(
                        hostState = dialogHostState,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SplashScreen(text: String) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Brandy", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(20.dp))
            LoadingIndicator()
            Spacer(Modifier.height(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RestoreFailed(message: String, onRetry: () -> Unit, onLogout: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Brandy", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            InlineNotice(message.ifBlank { "暂时无法连接服务" }, isError = true)
            Spacer(Modifier.height(16.dp))
            PrimaryActionButton("重试", onRetry)
            Spacer(Modifier.height(10.dp))
            androidx.compose.material3.TextButton(shapes = ButtonDefaults.shapes(), onClick = onLogout) { Text("退出登录") }
        }
    }
}
