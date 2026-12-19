package com.glassous.brandy.feature.me

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.data.repository.SessionState
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.PrimaryActionButton
import com.google.zxing.BarcodeFormat
import com.google.zxing.ResultPoint
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun extractQrUuid(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.startsWith("brandy://", ignoreCase = true) || trimmed.contains("uuid=")) {
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
        val param = uri?.getQueryParameter("uuid")?.trim()
        if (!param.isNullOrBlank()) return param
    }
    return trimmed
}

private enum class QrPhase { Scanning, Verifying, ReadyToConfirm, Confirming, Confirmed, Error }

private class QrLoginViewModel(
    private val container: AppContainer,
    initialUuid: String,
) : ViewModel() {
    var activeUuid by mutableStateOf("")
        private set
    var phase by mutableStateOf(QrPhase.Scanning)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        if (initialUuid.isNotBlank()) {
            onCodeDetected(initialUuid)
        }
    }

    fun onCodeDetected(raw: String) {
        if (phase != QrPhase.Scanning) return
        val uuid = extractQrUuid(raw)
        if (uuid.isBlank()) {
            error = "未识别到有效的登录二维码"
            phase = QrPhase.Error
            return
        }
        activeUuid = uuid
        phase = QrPhase.Verifying
        error = null
        viewModelScope.launch {
            try {
                container.service.scanQr(uuid)
                phase = QrPhase.ReadyToConfirm
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                error = e.message ?: "二维码已失效或不存在"
                phase = QrPhase.Error
            } catch (e: Exception) {
                error = e.message ?: "验证二维码失败"
                phase = QrPhase.Error
            }
        }
    }

    fun confirm() {
        val uuid = activeUuid
        if (uuid.isBlank() || phase != QrPhase.ReadyToConfirm) return
        phase = QrPhase.Confirming
        error = null
        viewModelScope.launch {
            try {
                container.service.confirmQr(uuid)
                phase = QrPhase.Confirmed
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                error = e.message ?: "确认登录失败"
                phase = QrPhase.ReadyToConfirm
            } catch (e: Exception) {
                error = e.message ?: "确认登录失败"
                phase = QrPhase.ReadyToConfirm
            }
        }
    }

    fun resetToScan() {
        activeUuid = ""
        error = null
        phase = QrPhase.Scanning
    }
}

@Composable
fun QrLoginScreen(
    container: AppContainer,
    initialUuid: String,
    onBack: () -> Unit,
) {
    val vm = appViewModel(key = "qr-login-$initialUuid") { QrLoginViewModel(it, initialUuid) }
    val state by container.session.state.collectAsStateWithLifecycle()
    val user = (state as? SessionState.LoggedIn)?.user
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var torchOn by remember { mutableStateOf(false) }
    var barcodeViewRef by remember { mutableStateOf<BarcodeView?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && initialUuid.isBlank()) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(initialUuid) {
        if (initialUuid.isNotBlank() && vm.activeUuid.isBlank()) {
            vm.onCodeDetected(initialUuid)
        }
    }

    // Resume / pause camera with phase & lifecycle
    val isScanning = vm.phase == QrPhase.Scanning
    DisposableEffect(barcodeViewRef, lifecycleOwner, isScanning, hasCameraPermission) {
        val view = barcodeViewRef
        fun syncCamera(resumed: Boolean) {
            if (view == null) return
            if (resumed && isScanning && hasCameraPermission) {
                runCatching { view.resume() }
            } else {
                runCatching {
                    view.setTorch(false)
                    torchOn = false
                    view.pause()
                }
            }
        }
        syncCamera(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> syncCamera(true)
                Lifecycle.Event.ON_PAUSE -> syncCamera(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching {
                view?.setTorch(false)
                view?.pause()
            }
        }
    }

    val scrimAlpha by animateFloatAsState(
        targetValue = if (isScanning) 0.56f else 0.78f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "scrimAlpha",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Live full-screen portrait camera preview
        if (hasCameraPermission) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    BarcodeView(ctx).apply {
                        decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
                        cameraSettings.isAutoFocusEnabled = true
                        cameraSettings.isContinuousFocusEnabled = true
                        decodeContinuous(
                            object : BarcodeCallback {
                                override fun barcodeResult(result: BarcodeResult?) {
                                    val text = result?.text?.trim().orEmpty()
                                    if (text.isNotEmpty() && vm.phase == QrPhase.Scanning) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        vm.onCodeDetected(text)
                                    }
                                }

                                override fun possibleResultPoints(resultPoints: MutableList<ResultPoint>?) = Unit
                            },
                        )
                        barcodeViewRef = this
                    }
                },
            )
        }

        // Viewfinder cutout scrim + animated brackets + scan line
        ScannerOverlay(
            scrimAlpha = scrimAlpha,
            showScanner = isScanning && hasCameraPermission,
            accentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxSize(),
        )

        // Subtle floating top bar ("扫码")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.36f),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White,
                    )
                }
            }
            Text(
                text = "扫码",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Surface(
                shape = CircleShape,
                color = if (torchOn) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.36f),
            ) {
                IconButton(
                    enabled = hasCameraPermission && isScanning,
                    onClick = {
                        val next = !torchOn
                        torchOn = next
                        runCatching { barcodeViewRef?.setTorch(next) }
                    },
                ) {
                    Icon(
                        imageVector = if (torchOn) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff,
                        contentDescription = if (torchOn) "关闭手电筒" else "打开手电筒",
                        tint = if (torchOn) MaterialTheme.colorScheme.onPrimary else Color.White,
                    )
                }
            }
        }

        // Bottom hint when scanning
        AnimatedVisibility(
            visible = isScanning && hasCameraPermission,
            enter = fadeIn(tween(260)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 84.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.42f),
            ) {
                Text(
                    text = "将 Web 端登录二维码放入框内",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }

        // Permission denied state
        AnimatedVisibility(
            visible = !hasCameraPermission && isScanning,
            enter = fadeIn(tween(260)) + scaleIn(initialScale = 0.94f),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 28.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icons.Outlined.QrCodeScanner,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp),
                    )
                    Text("需要相机权限", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "请允许 Brandy 使用相机以扫描 Web 端登录二维码。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    PrimaryActionButton("授权相机", { permissionLauncher.launch(Manifest.permission.CAMERA) })
                }
            }
        }

        // Smooth animated confirmation panel transition (Verifying -> ReadyToConfirm -> Confirming -> Confirmed / Error)
        AnimatedVisibility(
            visible = !isScanning,
            enter = fadeIn(tween(260)) + slideInVertically(
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { it / 2 },
            ) + scaleIn(
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                initialScale = 0.92f,
            ),
            exit = fadeOut(tween(200)) + slideOutVertically(
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                targetOffsetY = { it / 2 },
            ) + scaleOut(tween(200), targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 12.dp,
            ) {
                AnimatedContent(
                    targetState = vm.phase,
                    transitionSpec = {
                        (fadeIn(tween(240)) + scaleIn(initialScale = 0.95f, animationSpec = spring(dampingRatio = 0.8f)))
                            .togetherWith(fadeOut(tween(150)) + scaleOut(targetScale = 0.96f))
                    },
                    label = "qrConfirmTransition",
                ) { phase ->
                    when (phase) {
                        QrPhase.Verifying -> Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(40.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.5.dp,
                            )
                            Text("正在验证二维码…", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                        }

                        QrPhase.ReadyToConfirm, QrPhase.Confirming -> Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (user != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                ) {
                                    Box(Modifier.padding(5.dp)) {
                                        AppAvatar(user.avatar, user.displayName, 68.dp)
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(user.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                Text("@${user.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(14.dp))
                            }
                            Text(
                                "确认登录 Brandy Web 端",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                vm.error ?: "如非本人操作，请立即取消",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (vm.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(22.dp))
                            PrimaryActionButton(
                                text = "确认登录",
                                onClick = vm::confirm,
                                loading = phase == QrPhase.Confirming,
                            )
                            Spacer(Modifier.height(10.dp))
                            FilledTonalButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = vm::resetToScan,
                                enabled = phase != QrPhase.Confirming,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("取消")
                            }
                        }

                        QrPhase.Confirmed -> Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 30.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(68.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(38.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text("已确认登录 Web 端", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "请返回浏览器继续使用 Brandy",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(22.dp))
                            PrimaryActionButton("完成", onBack)
                        }

                        QrPhase.Error -> Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.size(64.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text("无法识别二维码", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                vm.error ?: "二维码已失效或格式不正确",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(22.dp))
                            PrimaryActionButton("重新扫码", vm::resetToScan)
                        }

                        QrPhase.Scanning -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerOverlay(
    scrimAlpha: Float,
    showScanner: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "scanBeam")
    val beamProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "beamProgress",
    )
    val frameAlpha by animateFloatAsState(
        targetValue = if (showScanner) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "frameAlpha",
    )

    Canvas(
        modifier = modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        drawRect(color = Color.Black.copy(alpha = scrimAlpha))

        val frameSize = size.minDimension * 0.66f
        val left = (size.width - frameSize) / 2f
        val top = (size.height - frameSize) / 2f - size.height * 0.05f
        val cornerRadius = 26.dp.toPx()

        if (frameAlpha > 0.01f) {
            // Clear transparent cutout
            drawRoundRect(
                color = Color.Transparent,
                topLeft = Offset(left, top),
                size = Size(frameSize, frameSize),
                cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                blendMode = BlendMode.Clear,
            )

            // Subtle outline around cutout
            drawRoundRect(
                color = Color.White.copy(alpha = 0.25f * frameAlpha),
                topLeft = Offset(left, top),
                size = Size(frameSize, frameSize),
                cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                style = Stroke(width = 1.2.dp.toPx()),
            )

            // Corner brackets
            val stroke = 4.dp.toPx()
            val len = 30.dp.toPx()
            val bracketColor = Color.White.copy(alpha = 0.95f * frameAlpha)
            val r = left + frameSize
            val b = top + frameSize

            // Top-left
            drawLine(bracketColor, Offset(left, top + len), Offset(left, top + cornerRadius * 0.4f), stroke, StrokeCap.Round)
            drawLine(bracketColor, Offset(left + cornerRadius * 0.4f, top), Offset(left + len, top), stroke, StrokeCap.Round)
            // Top-right
            drawLine(bracketColor, Offset(r - len, top), Offset(r - cornerRadius * 0.4f, top), stroke, StrokeCap.Round)
            drawLine(bracketColor, Offset(r, top + cornerRadius * 0.4f), Offset(r, top + len), stroke, StrokeCap.Round)
            // Bottom-left
            drawLine(bracketColor, Offset(left, b - len), Offset(left, b - cornerRadius * 0.4f), stroke, StrokeCap.Round)
            drawLine(bracketColor, Offset(left + cornerRadius * 0.4f, b), Offset(left + len, b), stroke, StrokeCap.Round)
            // Bottom-right
            drawLine(bracketColor, Offset(r - len, b), Offset(r - cornerRadius * 0.4f, b), stroke, StrokeCap.Round)
            drawLine(bracketColor, Offset(r, b - cornerRadius * 0.4f), Offset(r, b - len), stroke, StrokeCap.Round)

            // Smooth animated scan beam
            val beamInset = 18.dp.toPx()
            val beamY = top + beamInset + (frameSize - beamInset * 2f) * beamProgress
            val beamBrush = Brush.horizontalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0f),
                    accentColor.copy(alpha = 0.95f * frameAlpha),
                    Color.White.copy(alpha = 0.95f * frameAlpha),
                    accentColor.copy(alpha = 0.95f * frameAlpha),
                    accentColor.copy(alpha = 0f),
                ),
                startX = left + beamInset,
                endX = r - beamInset,
            )
            drawLine(
                brush = beamBrush,
                start = Offset(left + beamInset, beamY),
                end = Offset(r - beamInset, beamY),
                strokeWidth = 2.6.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}
