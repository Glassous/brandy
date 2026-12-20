package com.glassous.brandy.feature.auth

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.PrimaryActionButton
import com.glassous.glescompose.glass.LiquidGlassSegmentedControl
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.glescompose.glass.rememberSolidColorBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class AuthMode(val label: String) {
    Password("密码登录"), Code("验证码"), Register("注册"), Reset("找回密码")
}

private data class AuthUi(
    val mode: AuthMode = AuthMode.Password,
    val username: String = "", val password: String = "", val email: String = "",
    val code: String = "", val nickname: String = "",
    val busy: Boolean = false, val sending: Boolean = false,
    val notice: String = "", val error: String = "",
)

private class AuthViewModel(private val container: AppContainer) : ViewModel() {
    var ui by mutableStateOf(AuthUi())
        private set

    fun mode(value: AuthMode) { ui = AuthUi(mode = value) }
    fun username(v: String) { ui = ui.copy(username = v, error = "") }
    fun password(v: String) { ui = ui.copy(password = v, error = "") }
    fun email(v: String) { ui = ui.copy(email = v, error = "") }
    fun code(v: String) { ui = ui.copy(code = v, error = "") }
    fun nickname(v: String) { ui = ui.copy(nickname = v, error = "") }

    fun sendCode() {
        if (ui.sending || ui.email.isBlank()) return
        viewModelScope.launch {
            ui = ui.copy(sending = true, error = "", notice = "")
            try {
                val purpose = when (ui.mode) { AuthMode.Register -> "register"; AuthMode.Reset -> "reset"; else -> "login" }
                container.service.sendCode(ui.email.trim(), purpose)
                ui = ui.copy(sending = false, notice = "验证码已发送，请检查邮箱")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { ui = ui.copy(sending = false, error = e.message ?: "发送失败") }
        }
    }

    fun submit() {
        if (ui.busy) return
        viewModelScope.launch {
            ui = ui.copy(busy = true, error = "", notice = "")
            try {
                when (ui.mode) {
                    AuthMode.Password -> {
                        val token = container.service.auth("/api/auth/login", mapOf("username" to ui.username.trim(), "password" to ui.password))
                        container.session.login(token)
                    }
                    AuthMode.Code -> {
                        val token = container.service.auth("/api/auth/login-code", mapOf("email" to ui.email.trim(), "code" to ui.code.trim()))
                        container.session.login(token)
                    }
                    AuthMode.Register -> {
                        val token = container.service.auth("/api/auth/register", mapOf(
                            "username" to ui.username.trim(), "nickname" to ui.nickname.trim(), "email" to ui.email.trim(),
                            "code" to ui.code.trim(), "password" to ui.password,
                        ))
                        container.session.login(token)
                    }
                    AuthMode.Reset -> {
                        container.api.text("/api/auth/reset-password", "POST", mapOf("email" to ui.email.trim(), "code" to ui.code.trim(), "new_password" to ui.password), auth = false)
                        ui = AuthUi(mode = AuthMode.Password, notice = "密码已重置，请使用新密码登录")
                    }
                }
                if (ui.mode != AuthMode.Reset) ui = ui.copy(busy = false)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { ui = ui.copy(busy = false, error = e.message ?: "请求失败") }
        }
    }
}

@Composable
fun AuthScreen() {
    val vm = appViewModel { AuthViewModel(it) }
    val ui = vm.ui
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface))
        )
    ) {
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 24.dp, vertical = 28.dp)
        ) {
            Spacer(Modifier.height(36.dp))
            Text("Brandy", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("和重要的人，保持联系", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 1.dp, shadowElevation = 2.dp) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val authOptions = remember { AuthMode.entries.map { it to it.label } }
                    val segBackdrop = rememberSolidColorBackdrop(MaterialTheme.colorScheme.surfaceContainerLow)
                    androidx.compose.runtime.CompositionLocalProvider(LocalPageContentBackdrop provides segBackdrop) {
                        LiquidGlassSegmentedControl(
                            options = authOptions,
                            selected = ui.mode,
                            onSelect = { vm.mode(it) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (ui.mode == AuthMode.Register) {
                        FormTextField(ui.nickname, vm::nickname, "昵称")
                        FormTextField(ui.username, vm::username, "用户名")
                    } else if (ui.mode == AuthMode.Password) {
                        FormTextField(ui.username, vm::username, "用户名或邮箱")
                    }
                    if (ui.mode == AuthMode.Code || ui.mode == AuthMode.Register || ui.mode == AuthMode.Reset) {
                        FormTextField(ui.email, vm::email, "邮箱", keyboardType = KeyboardType.Email)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FormTextField(ui.code, vm::code, "邮箱验证码", modifier = Modifier.weight(1f))
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = vm::sendCode, enabled = !ui.sending) { Text(if (ui.sending) "发送中…" else "发送验证码") }
                        }
                    }
                    if (ui.mode != AuthMode.Code) {
                        FormTextField(
                            ui.password, vm::password,
                            when (ui.mode) { AuthMode.Reset -> "新密码"; AuthMode.Register -> "设置密码"; else -> "密码" },
                            password = true, keyboardType = KeyboardType.Password,
                        )
                    }
                    if (ui.notice.isNotBlank()) InlineNotice(ui.notice)
                    if (ui.error.isNotBlank()) InlineNotice(ui.error, isError = true)
                    Spacer(Modifier.height(2.dp))
                    val actionLabel = when (ui.mode) { AuthMode.Register -> "注册并登录"; AuthMode.Reset -> "重置密码"; else -> "登录" }
                    PrimaryActionButton(actionLabel, vm::submit, loading = ui.busy, enabled = when (ui.mode) {
                        AuthMode.Password -> ui.username.isNotBlank() && ui.password.isNotBlank()
                        AuthMode.Code -> ui.email.isNotBlank() && ui.code.isNotBlank()
                        AuthMode.Register -> ui.username.isNotBlank() && ui.nickname.isNotBlank() && ui.email.isNotBlank() && ui.code.isNotBlank() && ui.password.isNotBlank()
                        AuthMode.Reset -> ui.email.isNotBlank() && ui.code.isNotBlank() && ui.password.isNotBlank()
                    })
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("登录即表示你同意合理使用本服务，并妥善保管账号信息。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
        }
    }
}
