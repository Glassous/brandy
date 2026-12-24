package com.glassous.brandy.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.R
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.BrandyGlassInfoBanner
import com.glassous.brandy.ui.components.BrandySpecularGlassCard
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.PrimaryActionButton
import com.glassous.brandy.ui.components.brandyTactilePress
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.glass.LiquidGlassSegmentedControl
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.glescompose.glass.rememberSolidColorBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AuthPage(val depth: Int) {
    Login(0),
    Register(1),
    Reset(1),
}

private enum class LoginMethod(val label: String) {
    Password("密码登录"),
    Code("验证码"),
}

private data class AuthUi(
    val page: AuthPage = AuthPage.Login,
    val loginMethod: LoginMethod = LoginMethod.Password,
    val registerStep: Int = 0, // 0 = 账号信息, 1 = 邮箱验证
    val username: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val email: String = "",
    val code: String = "",
    val nickname: String = "",
    val busy: Boolean = false,
    val sending: Boolean = false,
    val countdown: Int = 0,
    val notice: String = "",
    val error: String = "",
    val errorSeq: Int = 0,
)

private class AuthViewModel(private val container: AppContainer) : ViewModel() {
    var ui by mutableStateOf(AuthUi())
        private set

    private var timerJob: Job? = null

    fun go(page: AuthPage) {
        ui = ui.copy(page = page, registerStep = 0, error = "", notice = "", code = "")
    }

    fun loginMethod(method: LoginMethod) {
        ui = ui.copy(loginMethod = method, error = "", notice = "")
    }

    fun registerStep(step: Int) {
        ui = ui.copy(registerStep = step.coerceIn(0, 1), error = "", notice = "")
    }

    fun username(v: String) { ui = ui.copy(username = v, error = "") }
    fun password(v: String) { ui = ui.copy(password = v, error = "") }
    fun confirmPassword(v: String) { ui = ui.copy(confirmPassword = v, error = "") }
    fun email(v: String) { ui = ui.copy(email = v, error = "") }
    fun code(v: String) { ui = ui.copy(code = v.filter { it.isDigit() }.take(6), error = "") }
    fun nickname(v: String) { ui = ui.copy(nickname = v, error = "") }

    private fun fail(message: String) {
        ui = ui.copy(busy = false, sending = false, error = message, errorSeq = ui.errorSeq + 1)
    }

    private fun startCountdown() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            for (s in 60 downTo 1) {
                ui = ui.copy(countdown = s)
                delay(1000)
            }
            ui = ui.copy(countdown = 0)
        }
    }

    fun sendCode() {
        if (ui.sending || ui.countdown > 0 || ui.email.isBlank()) return
        val email = ui.email.trim()
        if (!email.contains("@") || !email.contains(".")) {
            fail("请输入有效的邮箱地址")
            return
        }
        viewModelScope.launch {
            ui = ui.copy(sending = true, error = "", notice = "")
            try {
                val purpose = when (ui.page) {
                    AuthPage.Register -> "register"
                    AuthPage.Reset -> "reset"
                    AuthPage.Login -> "login"
                }
                container.service.sendCode(email, purpose)
                ui = ui.copy(sending = false, notice = "验证码已发送至邮箱，请注意查收")
                startCountdown()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e.message ?: "验证码发送失败")
            }
        }
    }

    fun nextRegisterStep() {
        if (ui.nickname.trim().length < 2) {
            fail("昵称至少 2 个字符")
            return
        }
        if (ui.username.trim().length < 3) {
            fail("用户名至少 3 个字符")
            return
        }
        if (ui.password.length < 6) {
            fail("密码至少 6 个字符")
            return
        }
        if (ui.confirmPassword != ui.password) {
            fail("两次输入的密码不一致")
            return
        }
        ui = ui.copy(registerStep = 1, error = "", notice = "")
    }

    fun submit() {
        if (ui.busy) return
        viewModelScope.launch {
            ui = ui.copy(busy = true, error = "", notice = "")
            try {
                when (ui.page) {
                    AuthPage.Login -> {
                        val token = if (ui.loginMethod == LoginMethod.Password) {
                            container.service.auth(
                                "/api/auth/login",
                                mapOf("username" to ui.username.trim(), "password" to ui.password),
                            )
                        } else {
                            container.service.auth(
                                "/api/auth/login-code",
                                mapOf("email" to ui.email.trim(), "code" to ui.code.trim()),
                            )
                        }
                        container.session.login(token)
                        ui = ui.copy(busy = false)
                    }
                    AuthPage.Register -> {
                        val token = container.service.auth(
                            "/api/auth/register",
                            mapOf(
                                "username" to ui.username.trim(),
                                "nickname" to ui.nickname.trim(),
                                "email" to ui.email.trim(),
                                "code" to ui.code.trim(),
                                "password" to ui.password,
                            ),
                        )
                        container.session.login(token)
                        ui = ui.copy(busy = false)
                    }
                    AuthPage.Reset -> {
                        container.api.text(
                            "/api/auth/reset-password",
                            "POST",
                            mapOf(
                                "email" to ui.email.trim(),
                                "code" to ui.code.trim(),
                                "new_password" to ui.password,
                            ),
                            auth = false,
                        )
                        ui = AuthUi(
                            page = AuthPage.Login,
                            loginMethod = LoginMethod.Password,
                            username = ui.email.trim(),
                            notice = "密码已重置，请使用新密码登录",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e.message ?: "请求失败，请稍后重试")
            }
        }
    }
}

@Composable
fun AuthScreen() {
    val vm = appViewModel { AuthViewModel(it) }
    val ui = vm.ui
    val haptic = LocalHapticFeedback.current
    val cardBase = MaterialTheme.colorScheme.surfaceContainerLowest
    val cardBackdrop = rememberSolidColorBackdrop(cardBase)

    // 返回键：子页面或注册第二步优雅退回
    BackHandler(enabled = ui.page != AuthPage.Login) {
        if (ui.page == AuthPage.Register && ui.registerStep == 1) {
            vm.registerStep(0)
        } else {
            vm.go(AuthPage.Login)
        }
    }

    // 首次入场编排动画（Logo → 标题 → 卡片 → 底部链接）
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    val heroScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.72f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 260f),
        label = "authHeroScale",
    )
    val heroAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "authHeroAlpha",
    )
    val cardOffsetY by animateDpAsState(
        targetValue = if (entered) 0.dp else 28.dp,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 320f),
        label = "authCardY",
    )
    val cardAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(480, delayMillis = 80, easing = FastOutSlowInEasing),
        label = "authCardAlpha",
    )

    // 错误抖动动效 + 触觉反馈
    val shakeX = remember { Animatable(0f) }
    var lastErrorSeq by remember { mutableIntStateOf(0) }
    LaunchedEffect(ui.errorSeq) {
        if (ui.errorSeq > lastErrorSeq && ui.error.isNotBlank()) {
            lastErrorSeq = ui.errorSeq
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val offsets = listOf(-12f, 12f, -9f, 9f, -5f, 5f, 0f)
            for (target in offsets) {
                shakeX.animateTo(target, tween(42, easing = FastOutSlowInEasing))
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        CompositionLocalProvider(LocalPageContentBackdrop provides cardBackdrop) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Spacer(Modifier.height(16.dp))

                // 顶部居左区域：真实 Brandy 图标 + 标题（与全 App 左对齐节奏统一）
                AnimatedContent(
                    targetState = ui.page,
                    transitionSpec = {
                        (fadeIn(tween(260)) + slideInHorizontally { if (targetState.depth > initialState.depth) it / 4 else -it / 4 })
                            .togetherWith(fadeOut(tween(180)) + slideOutHorizontally { if (targetState.depth > initialState.depth) -it / 5 else it / 5 })
                    },
                    label = "authHeader",
                ) { page ->
                    if (page == AuthPage.Login) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = 0.96f + 0.04f * heroScale
                                    scaleY = 0.96f + 0.04f * heroScale
                                    alpha = heroAlpha
                                },
                            horizontalAlignment = Alignment.Start,
                        ) {
                            BrandAppIcon()
                            Spacer(Modifier.height(18.dp))
                            Text(
                                text = "Brandy",
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp,
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "即时通讯与云端空间，尽在一处",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            IconButton(
                                shapes = IconButtonDefaults.shapes(),
                                onClick = {
                                    if (page == AuthPage.Register && ui.registerStep == 1) vm.registerStep(0)
                                    else vm.go(AuthPage.Login)
                                },
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), CircleShape),
                            ) {
                                Icon(BrandyIcons.ArrowBack, contentDescription = "返回")
                            }
                            Spacer(Modifier.height(18.dp))
                            Text(
                                text = if (page == AuthPage.Register) "创建账号" else "找回密码",
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.4).sp,
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (page == AuthPage.Register) {
                                    if (ui.registerStep == 0) "第 1 步 · 设置你的个人资料与密码" else "第 2 步 · 验证你的邮箱"
                                } else {
                                    "通过绑定的邮箱验证码重置密码"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))

                // 主卡片容器（克制柔和的镜面微描边 + 弹性高度伸缩 + 错误阻尼抖动）
                BrandySpecularGlassCard(
                    shape = RoundedCornerShape(28.dp),
                    blurRadius = 0.dp,
                    elevation = 4.dp,
                    accentTint = cardBase,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationY = cardOffsetY.toPx()
                            translationX = shakeX.value * density
                            alpha = cardAlpha
                        }
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = 0.80f,
                                stiffness = 360f,
                            ),
                        ),
                ) {
                    AnimatedContent(
                        targetState = ui.page to (if (ui.page == AuthPage.Register) ui.registerStep else 0),
                        transitionSpec = {
                            val forward = targetState.first.depth > initialState.first.depth ||
                                (targetState.first == initialState.first && targetState.second > initialState.second)
                            val enter = slideInHorizontally(
                                animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
                            ) { width -> if (forward) width / 3 else -width / 3 } +
                                fadeIn(tween(240)) +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(240))
                            val exit = slideOutHorizontally(
                                animationSpec = tween(200, easing = FastOutSlowInEasing),
                            ) { width -> if (forward) -width / 4 else width / 4 } +
                                fadeOut(tween(150)) +
                                scaleOut(targetScale = 0.97f, animationSpec = tween(180))
                            (enter togetherWith exit).using(SizeTransform(clip = false))
                        },
                        label = "authPageContent",
                    ) { (page, step) ->
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            when (page) {
                                AuthPage.Login -> LoginPageContent(ui, vm)
                                AuthPage.Register -> RegisterPageContent(ui, vm, step)
                                AuthPage.Reset -> ResetPageContent(ui, vm)
                            }

                            AnimatedVisibility(
                                visible = ui.notice.isNotBlank(),
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                BrandyGlassInfoBanner(
                                    modifier = Modifier.fillMaxWidth(),
                                    tone = MaterialTheme.colorScheme.primary,
                                ) {
                                    Icon(BrandyIcons.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Text(ui.notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }

                            AnimatedVisibility(
                                visible = ui.error.isNotBlank(),
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                BrandyGlassInfoBanner(
                                    modifier = Modifier.fillMaxWidth(),
                                    tone = MaterialTheme.colorScheme.error,
                                ) {
                                    Icon(BrandyIcons.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    Text(ui.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                // 底部切换入口（登录 ↔ 注册）
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = ui.page,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                        label = "authFooter",
                    ) { page ->
                        val footerInteraction = remember { MutableInteractionSource() }
                        when (page) {
                            AuthPage.Login -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Text("还没有账号？", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = "立即注册",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .brandyTactilePress(footerInteraction, pressedScale = 0.94f)
                                        .clip(CircleShape)
                                        .clickable(interactionSource = footerInteraction, indication = null) {
                                            vm.go(AuthPage.Register)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                            else -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Text("想起账号了？", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = "返回登录",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .brandyTactilePress(footerInteraction, pressedScale = 0.94f)
                                        .clip(CircleShape)
                                        .clickable(interactionSource = footerInteraction, indication = null) {
                                            vm.go(AuthPage.Login)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "登录即表示你同意合理使用本服务并妥善保管账号凭据",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun LoginPageContent(ui: AuthUi, vm: AuthViewModel) {
    val options = remember { LoginMethod.entries.map { it to it.label } }
    LiquidGlassSegmentedControl(
        options = options,
        selected = ui.loginMethod,
        onSelect = vm::loginMethod,
        modifier = Modifier.fillMaxWidth(),
    )

    Spacer(Modifier.height(2.dp))

    AnimatedContent(
        targetState = ui.loginMethod,
        transitionSpec = {
            val forward = targetState == LoginMethod.Code
            (fadeIn(tween(220)) + slideInHorizontally { if (forward) it / 4 else -it / 4 })
                .togetherWith(fadeOut(tween(150)) + slideOutHorizontally { if (forward) -it / 4 else it / 4 })
        },
        label = "loginMethodFields",
    ) { method ->
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (method == LoginMethod.Password) {
                FormTextField(ui.username, vm::username, "用户名或邮箱")
                FormTextField(ui.password, vm::password, "密码", password = true, keyboardType = KeyboardType.Password)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { vm.go(AuthPage.Reset) },
                    ) {
                        Text("忘记密码？", style = MaterialTheme.typography.labelLarge)
                    }
                }
            } else {
                FormTextField(ui.email, vm::email, "绑定邮箱", keyboardType = KeyboardType.Email)
                VerificationCodeRow(ui, vm)
            }
        }
    }

    val enabled = if (ui.loginMethod == LoginMethod.Password) {
        ui.username.isNotBlank() && ui.password.isNotBlank()
    } else {
        ui.email.isNotBlank() && ui.code.length == 6
    }
    PrimaryActionButton("登录", vm::submit, enabled = enabled, loading = ui.busy)
}

@Composable
private fun RegisterPageContent(ui: AuthUi, vm: AuthViewModel, step: Int) {
    // 丝滑进度指示条
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(2) { idx ->
            val filled by animateColorAsState(
                targetValue = if (idx <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                animationSpec = tween(320),
                label = "stepBar$idx",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(filled),
            )
        }
    }

    if (step == 0) {
        FormTextField(ui.nickname, vm::nickname, "昵称（至少 2 个字符）")
        FormTextField(ui.username, vm::username, "用户名（登录唯一标识）")
        FormTextField(ui.password, vm::password, "设置密码（至少 6 位）", password = true, keyboardType = KeyboardType.Password)
        PasswordStrengthMeter(ui.password)
        FormTextField(ui.confirmPassword, vm::confirmPassword, "确认密码", password = true, keyboardType = KeyboardType.Password)
        Spacer(Modifier.height(4.dp))
        PrimaryActionButton(
            text = "下一步",
            onClick = vm::nextRegisterStep,
            enabled = ui.nickname.isNotBlank() && ui.username.isNotBlank() && ui.password.isNotBlank() && ui.confirmPassword.isNotBlank(),
        )
    } else {
        Text(
            text = "我们将向你的邮箱发送 6 位验证码以完成注册",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FormTextField(ui.email, vm::email, "邮箱地址", keyboardType = KeyboardType.Email)
        VerificationCodeRow(ui, vm)
        Spacer(Modifier.height(4.dp))
        PrimaryActionButton(
            text = "完成注册并登录",
            onClick = vm::submit,
            enabled = ui.email.isNotBlank() && ui.code.length == 6,
            loading = ui.busy,
        )
    }
}

@Composable
private fun ResetPageContent(ui: AuthUi, vm: AuthViewModel) {
    FormTextField(ui.email, vm::email, "绑定邮箱", keyboardType = KeyboardType.Email)
    VerificationCodeRow(ui, vm)
    FormTextField(ui.password, vm::password, "新密码（至少 6 位）", password = true, keyboardType = KeyboardType.Password)
    PasswordStrengthMeter(ui.password)
    Spacer(Modifier.height(4.dp))
    PrimaryActionButton(
        text = "重置密码",
        onClick = vm::submit,
        enabled = ui.email.isNotBlank() && ui.code.length == 6 && ui.password.length >= 6,
        loading = ui.busy,
    )
}

@Composable
private fun VerificationCodeRow(ui: AuthUi, vm: AuthViewModel) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FormTextField(
            value = ui.code,
            onValueChange = vm::code,
            label = "6 位验证码",
            keyboardType = KeyboardType.Number,
            modifier = Modifier.weight(1f),
        )
        val canSend = !ui.sending && ui.countdown == 0 && ui.email.isNotBlank()
        val interaction = remember { MutableInteractionSource() }
        val bg by animateColorAsState(
            targetValue = if (canSend) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            label = "codeBtnBg",
        )
        Box(
            modifier = Modifier
                .height(52.dp)
                .brandyTactilePress(interaction, pressedScale = 0.94f, haptic = canSend)
                .clip(RoundedCornerShape(14.dp))
                .background(bg)
                .clickable(enabled = canSend, interactionSource = interaction, indication = null, onClick = vm::sendCode)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (ui.sending) {
                LoadingIndicator(modifier = Modifier.size(18.dp))
            } else {
                Text(
                    text = if (ui.countdown > 0) "${ui.countdown}s" else "获取验证码",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (canSend) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PasswordStrengthMeter(password: String) {
    val score = remember(password) {
        if (password.isEmpty()) 0
        else {
            var s = 0
            if (password.length >= 6) s++
            if (password.length >= 10 || (password.any { it.isDigit() } && password.any { it.isLetter() })) s++
            if (password.any { !it.isLetterOrDigit() } && password.length >= 8) s++
            s.coerceIn(1, 3)
        }
    }
    AnimatedVisibility(visible = password.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val activeColor = when (score) {
                1 -> MaterialTheme.colorScheme.error
                2 -> Color(0xFFD97706)
                else -> Color(0xFF2E7358)
            }
            repeat(3) { idx ->
                val c by animateColorAsState(
                    targetValue = if (idx < score) activeColor else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    animationSpec = tween(260),
                    label = "pwdBar$idx",
                )
                Box(Modifier.weight(1f).height(3.5.dp).clip(CircleShape).background(c))
            }
            Text(
                text = when (score) { 1 -> "较弱"; 2 -> "适中"; else -> "很强" },
                style = MaterialTheme.typography.labelSmall,
                color = activeColor,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun BrandAppIcon() {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White,
        shadowElevation = 6.dp,
        modifier = Modifier
            .size(60.dp)
            .border(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.5f else 0.4f),
                shape = shape,
            ),
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_foreground),
            contentDescription = "Brandy",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // 放大矢量云朵主体，去除 launcher 安全区多余留白
                    scaleX = 1.65f
                    scaleY = 1.65f
                },
        )
    }
}
