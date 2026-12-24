package com.glassous.brandy.feature.me

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.glassous.brandy.ui.icons.BrandyIcons








import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.BuildConfig
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.data.model.User
import com.glassous.brandy.data.model.VipStatusDto
import com.glassous.brandy.data.repository.SessionState
import com.glassous.brandy.navigation.BrandyOrigins
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.BrandyGlassInfoBanner
import com.glassous.brandy.ui.components.BrandyGlassPillChip
import com.glassous.brandy.ui.components.BrandyShimmerBlock
import com.glassous.brandy.ui.components.BrandySpecularGlassCard
import com.glassous.brandy.ui.components.ConfirmDialog
import com.glassous.brandy.ui.components.DetailPage
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.PrimaryActionButton
import com.glassous.brandy.ui.components.SettingRow
import com.glassous.brandy.ui.components.VipBadge
import com.glassous.brandy.ui.components.VipBadgeState
import com.glassous.brandy.ui.formatFileSize
import com.glassous.glescompose.glass.LiquidGlassSegmentedControl
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.glescompose.glass.LocalPageContentBackdrop
import com.glassous.glescompose.glass.rememberSolidColorBackdrop
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.brandy.ui.components.BrandyPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeScreen(
    container: AppContainer, bottomPadding: Dp,
    onEditCard: () -> Unit, onEdit: () -> Unit, onSecurity: () -> Unit, onVip: () -> Unit, onAppearance: () -> Unit, onAbout: () -> Unit,
) {
    val state by container.session.state.collectAsStateWithLifecycle()
    val user = (state as? SessionState.LoggedIn)?.user
    var vipStatus by remember { mutableStateOf<VipStatusDto?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }
    LaunchedEffect(user?.id) {
        if (user != null) {
            vipStatus = runCatching { container.service.vipStatus() }.getOrNull()
        }
    }
    val effectiveVip = vipStatus?.effective ?: false
    val permanentVip = effectiveVip && (vipStatus?.isPermanent == true)
    val expiredVip = (vipStatus?.isVip == true) && !effectiveVip
    val showVip = effectiveVip || expiredVip || (vipStatus == null && user?.isVip == true)
    val badgeState = when {
        permanentVip -> VipBadgeState.Permanent
        expiredVip -> VipBadgeState.Expired
        else -> VipBadgeState.Active
    }
    val expiresText = (vipStatus?.vipExpiresAt ?: user?.vipExpiresAt)?.take(10)
    val topPadding = pageTopBarTopPadding(extra = 4.dp)
    PageBackdropBox(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        topBar = {
            BrandyPageTopBar(
                title = "我的",
                onBack = null,
            )
        },
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = topPadding)) {
            if (user != null) {
                SharedCardOriginContainer(
                    origin = BrandyOrigins.MeEdit,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) { titleModifier ->
                    BrandySpecularGlassCard(
                        shape = RoundedCornerShape(24.dp),
                        accentTint = MaterialTheme.colorScheme.primaryContainer,
                        onClick = onEditCard,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppAvatar(user.avatar, user.displayName, 64.dp)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        user.displayName,
                                        modifier = titleModifier.weight(1f, fill = false),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                    )
                                    if (showVip) {
                                        Spacer(Modifier.width(8.dp))
                                        VipBadge(state = badgeState)
                                    }
                                }
                                Text("@" + user.username, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                                if (user.bio.isNotBlank()) Text(user.bio, maxLines = 2, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                            }
                            Icon(BrandyIcons.Edit, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
            if (effectiveVip) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable(onClick = onVip)) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(BrandyIcons.Vip, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (permanentVip) "永久 VIP 会员生效中" else "VIP 会员生效中" + (if (!expiresText.isNullOrBlank()) " · 至 $expiresText" else ""),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else if (user != null) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable(onClick = onVip)) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(BrandyIcons.Vip, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (expiredVip) "VIP 已过期 · 点击续费" else "升级 VIP · 享受更大云盘", color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Column {
                    SharedCardOriginContainer(origin = BrandyOrigins.MeEditRow, shape = RoundedCornerShape(18.dp)) { titleModifier ->
                        SettingRow(BrandyIcons.Edit, "编辑资料", onClick = onEdit, titleModifier = titleModifier)
                    }
                    SharedCardOriginContainer(origin = BrandyOrigins.MeSecurity, shape = RoundedCornerShape(18.dp)) { titleModifier ->
                        SettingRow(BrandyIcons.Lock, "账号安全", onClick = onSecurity, titleModifier = titleModifier)
                    }
                    SharedCardOriginContainer(origin = BrandyOrigins.MeVip, shape = RoundedCornerShape(18.dp)) { titleModifier ->
                        SettingRow(BrandyIcons.Vip, "会员兑换", onClick = onVip, titleModifier = titleModifier)
                    }
                    SharedCardOriginContainer(origin = BrandyOrigins.MeAppearance, shape = RoundedCornerShape(18.dp)) { titleModifier ->
                        SettingRow(BrandyIcons.Palette, "外观", onClick = onAppearance, titleModifier = titleModifier)
                    }
                    SharedCardOriginContainer(origin = BrandyOrigins.MeAbout, shape = RoundedCornerShape(18.dp)) { titleModifier ->
                        SettingRow(BrandyIcons.Info, "关于与更新", onClick = onAbout, titleModifier = titleModifier)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                SettingRow(BrandyIcons.Logout, "退出登录", onClick = { confirmLogout = true }, danger = true)
            }
            Spacer(Modifier.height(bottomPadding + 24.dp))
        }
    }
    if (confirmLogout) ConfirmDialog("退出登录", "本机上保存的聊天记录、草稿和缓存会被清除，重新登录后可从服务器恢复历史消息。", "退出登录", { confirmLogout = false; container.session.logout() }, { confirmLogout = false }, danger = true)
}
private data class ProfileForm(
    val nickname: String = "", val bio: String = "", val gender: String = "", val birthday: String = "",
    val country: String = "", val city: String = "", val website: String = "", val job: String = "",
    val customTransferPath: String = "",
)

private class EditProfileViewModel(private val container: AppContainer) : ViewModel() {
    private val current: User? get() = (container.session.state.value as? SessionState.LoggedIn)?.user
    var form by mutableStateOf(ProfileForm())
        private set
    var busy by mutableStateOf(false)
        private set
    var uploading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    private var loaded = false

    init { loadFrom(current) }
    private fun loadFrom(user: User?) {
        if (user != null && !loaded) {
            form = ProfileForm(user.nickname, user.bio, user.gender, user.birthday, user.country, user.city, user.website, user.job, user.customTransferPath)
            loaded = true
        }
    }
    fun update(value: ProfileForm) { form = value }
    fun save(onSaved: () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                val updated = container.service.updateProfile(mapOf(
                    "nickname" to form.nickname.trim(), "bio" to form.bio.trim(), "gender" to form.gender.trim(),
                    "birthday" to form.birthday.trim(), "country" to form.country.trim(), "city" to form.city.trim(),
                    "website" to form.website.trim(), "job" to form.job.trim(), "custom_transfer_path" to form.customTransferPath.trim(),
                ))
                container.session.updateUser(updated)
                error = null
                notice = "资料已保存"
                onSaved()
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "保存失败" }
            finally { busy = false }
        }
    }
    fun uploadAvatar(context: android.content.Context, uri: Uri) {
        if (uploading) return
        viewModelScope.launch {
            uploading = true
            try {
                val updated = container.service.uploadAvatar(context, uri)
                container.session.updateUser(updated)
                error = null
                notice = "头像已更新"
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "头像上传失败" }
            catch (e: Exception) { error = e.message ?: "头像上传失败" }
            finally { uploading = false }
        }
    }
}

@Composable
fun MeEditScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = appViewModel { EditProfileViewModel(it) }
    val state by container.session.state.collectAsStateWithLifecycle()
    val user = (state as? SessionState.LoggedIn)?.user
    val context = LocalContext.current
    val form = vm.form
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) vm.uploadAvatar(context, uri) }
    DetailPage(title = "编辑资料", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 20.dp)) {
            vm.error?.let { InlineNotice(it, isError = true) }
            if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.BottomEnd) {
                    AppAvatar(user?.avatar.orEmpty(), user?.displayName.orEmpty(), 84.dp)
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary, onClick = { picker.launch("image/*") }) {
                        Icon(BrandyIcons.Camera, "更换头像", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(8.dp).size(18.dp))
                    }
                }
            }
            if (vm.uploading) Text("正在上传头像…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            FormTextField(form.nickname, { vm.update(form.copy(nickname = it)) }, "昵称")
            Spacer(Modifier.height(10.dp))
            FormTextField(form.bio, { vm.update(form.copy(bio = it)) }, "简介", singleLine = false, minLines = 2)
            Spacer(Modifier.height(10.dp))
            FormTextField(form.gender, { vm.update(form.copy(gender = it)) }, "性别")
            Spacer(Modifier.height(10.dp))
            FormTextField(form.birthday, { vm.update(form.copy(birthday = it)) }, "生日（如 2000-01-01）")
            Spacer(Modifier.height(10.dp))
            FormTextField(form.country, { vm.update(form.copy(country = it)) }, "国家")
            Spacer(Modifier.height(10.dp))
            FormTextField(form.city, { vm.update(form.copy(city = it)) }, "城市")
            Spacer(Modifier.height(10.dp))
            FormTextField(form.website, { vm.update(form.copy(website = it)) }, "网站", keyboardType = KeyboardType.Uri)
            Spacer(Modifier.height(10.dp))
            FormTextField(form.job, { vm.update(form.copy(job = it)) }, "职业")
            Spacer(Modifier.height(10.dp))
            FormTextField(form.customTransferPath, { vm.update(form.copy(customTransferPath = it)) }, "自定义传输路径")
            Spacer(Modifier.height(18.dp))
            PrimaryActionButton("保存资料", { vm.save(onBack) }, enabled = form.nickname.trim().isNotEmpty(), loading = vm.busy)
            Spacer(Modifier.height(24.dp))
        }
    }
}

private class SecurityViewModel(private val container: AppContainer) : ViewModel() {
    var old by mutableStateOf("")
    var new by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var loadingSessions by mutableStateOf(true)
        private set
    var sessions by mutableStateOf<List<com.glassous.brandy.data.model.UserSessionDto>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set

    init { refreshSessions() }

    fun refreshSessions() {
        viewModelScope.launch {
            loadingSessions = true
            try {
                sessions = container.service.userSessions()
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "获取设备列表失败" }
            finally { loadingSessions = false }
        }
    }

    fun revoke(sid: String) {
        viewModelScope.launch {
            busy = true
            try {
                container.service.revokeSession(sid)
                notice = "已下线该设备"
                error = null
                refreshSessions()
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "下线失败" }
            finally { busy = false }
        }
    }

    fun revokeOthers() {
        viewModelScope.launch {
            busy = true
            try {
                container.service.revokeOtherSessions()
                notice = "已下线其他所有设备"
                error = null
                refreshSessions()
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "操作失败" }
            finally { busy = false }
        }
    }

    fun submit() {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                container.service.changePassword(old, new)
                old = ""; new = ""; notice = "密码已修改，其他设备会话已失效"; error = null
                refreshSessions()
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "修改失败" }
            finally { busy = false }
        }
    }
}

@Composable
fun MeSecurityScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = appViewModel { SecurityViewModel(it) }
    var revokeTarget by remember { mutableStateOf<com.glassous.brandy.data.model.UserSessionDto?>(null) }
    var confirmRevokeAll by remember { mutableStateOf(false) }

    DetailPage(title = "安全中心", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
            vm.error?.let { InlineNotice(it, isError = true, onRetry = vm::refreshSessions) }

            Text("修改密码", Modifier.padding(horizontal = 4.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            BrandySpecularGlassCard(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    FormTextField(vm.old, { vm.old = it }, "当前密码", password = true, keyboardType = KeyboardType.Password)
                    Spacer(Modifier.height(10.dp))
                    FormTextField(vm.new, { vm.new = it }, "新密码（至少 6 位）", password = true, keyboardType = KeyboardType.Password)
                    Spacer(Modifier.height(14.dp))
                    PrimaryActionButton("修改密码", vm::submit, enabled = vm.old.isNotBlank() && vm.new.length >= 6, loading = vm.busy)
                }
            }

            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("活跃登录设备", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (vm.sessions.count { !it.isCurrent } > 0) {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmRevokeAll = true }, enabled = !vm.busy) {
                        Text("下线其他设备", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            when {
                vm.loadingSessions -> Column(Modifier.padding(top = 8.dp)) {
                    repeat(2) {
                        BrandyShimmerBlock(Modifier.fillMaxWidth().height(72.dp).padding(vertical = 5.dp), shape = RoundedCornerShape(18.dp))
                    }
                }
                vm.sessions.isEmpty() -> BrandyGlassInfoBanner(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Icon(BrandyIcons.Devices, null, tint = MaterialTheme.colorScheme.primary)
                    Text("当前没有可管理的其他登录设备", style = MaterialTheme.typography.bodyMedium)
                }
                else -> Column(Modifier.padding(top = 6.dp)) {
                    vm.sessions.forEach { s ->
                        val icon = when {
                            s.deviceName.contains("Android", true) || s.deviceName.contains("iOS", true) -> BrandyIcons.Smartphone
                            s.deviceName.contains("桌面", true) -> BrandyIcons.Laptop
                            else -> BrandyIcons.Devices
                        }
                        BrandySpecularGlassCard(
                            shape = RoundedCornerShape(18.dp),
                            accentTint = if (s.isCurrent) MaterialTheme.colorScheme.primaryContainer else null,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(icon, null, tint = if (s.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(s.deviceName.ifBlank { "未知设备" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        if (s.isCurrent) {
                                            Spacer(Modifier.width(8.dp))
                                            BrandyGlassPillChip(label = "本机", selected = true, onClick = {})
                                        }
                                    }
                                    val meta = listOfNotNull(
                                        s.ip.takeIf { it.isNotBlank() },
                                        s.lastSeenAt.take(10).takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
                                    if (meta.isNotBlank()) {
                                        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (!s.isCurrent) {
                                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { revokeTarget = s }, enabled = !vm.busy) {
                                        Text("下线", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
    revokeTarget?.let { s ->
        ConfirmDialog(
            "下线设备",
            "确定要将「${s.deviceName.ifBlank { "未知设备" }}」退出登录吗？",
            "下线",
            { revokeTarget = null; vm.revoke(s.sessionId) },
            { revokeTarget = null },
            danger = true,
        )
    }
    if (confirmRevokeAll) {
        ConfirmDialog(
            "下线其他所有设备",
            "除当前设备外，所有已登录设备都需要重新验证登录。",
            "确认下线",
            { confirmRevokeAll = false; vm.revokeOthers() },
            { confirmRevokeAll = false },
            danger = true,
        )
    }
}

private class VipViewModel(private val container: AppContainer) : ViewModel() {
    var code by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    fun submit() {
        if (code.isBlank() || busy) return
        viewModelScope.launch {
            busy = true
            try {
                container.service.redeemVip(code.trim())
                code = ""; notice = "兑换成功"; error = null
                viewModelScope.launch {
                    try { container.session.updateUser(container.service.profile()) }
                    catch (e: CancellationException) { throw e }
                    catch (_: ApiException) {}
                }
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "兑换失败" }
            finally { busy = false }
        }
    }
}

@Composable
fun MeVipScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = appViewModel { VipViewModel(it) }
    val state by container.session.state.collectAsStateWithLifecycle()
    val user = (state as? SessionState.LoggedIn)?.user
    DetailPage(title = "会员兑换", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding).padding(20.dp)) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(if (user?.isVip == true) "会员已开通" else "开通 Brandy 会员", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Spacer(Modifier.height(4.dp))
                    Text("使用邀请码兑换会员时长与更大的云盘额度。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    if (user?.diskLimit != null && user.diskUsed != null) {
                        Spacer(Modifier.height(10.dp))
                        Text("云盘已用 ${formatFileSize(user.diskUsed)} / ${formatFileSize(user.diskLimit)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
            vm.error?.let { InlineNotice(it, isError = true) }
            FormTextField(vm.code, { vm.code = it }, "邀请码")
            Spacer(Modifier.height(18.dp))
            PrimaryActionButton("兑换会员", vm::submit, enabled = vm.code.isNotBlank(), loading = vm.busy)
        }
    }
}

@Composable
fun MeAppearanceScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val mode by container.prefs.themeMode.collectAsStateWithLifecycle()
    val liquidGlass by container.prefs.liquidGlassEnabled.collectAsStateWithLifecycle()
    val autoFloat by container.prefs.autoFloatOnBack.collectAsStateWithLifecycle()
    val largeThresholdMb by container.prefs.largeFileThresholdMb.collectAsStateWithLifecycle()
    val liveUpdateChip by container.prefs.liveUpdateMediaChipEnabled.collectAsStateWithLifecycle()
    val videoBgAudio by container.prefs.videoBackgroundAudioEnabled.collectAsStateWithLifecycle()
    var cacheBytes by remember { mutableStateOf(container.previewProgress.totalCacheBytes()) }

    val options = remember {
        listOf(
            "system" to "跟随系统",
            "light" to "浅色",
            "dark" to "深色",
        )
    }
    val thresholdOptions = remember {
        listOf(
            10 to "10 MB",
            20 to "20 MB",
            50 to "50 MB",
            0 to "关闭",
        )
    }
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    val segBackdrop = rememberSolidColorBackdrop(cardColor)
    val liveSupported = remember { com.glassous.brandy.feature.preview.media.BrandyMediaNotificationManager.isLiveUpdatePlatformSupported() }
    val liveGranted = remember(liveUpdateChip) {
        com.glassous.brandy.feature.preview.media.BrandyMediaNotificationManager.canPostLiveUpdates(context)
    }

    DetailPage(title = "外观与预览", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            Text("主题", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Surface(shape = RoundedCornerShape(18.dp), color = cardColor, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                androidx.compose.runtime.CompositionLocalProvider(LocalPageContentBackdrop provides segBackdrop) {
                    LiquidGlassSegmentedControl(
                        options = options,
                        selected = mode,
                        onSelect = { container.prefs.setTheme(it) },
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Surface(shape = RoundedCornerShape(18.dp), color = cardColor, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                SettingRow(
                    BrandyIcons.Palette,
                    "液态玻璃效果",
                    trailing = {
                        LiquidGlassSwitch(
                            checked = liquidGlass,
                            onCheckedChange = { container.prefs.setLiquidGlassEnabled(it) },
                        )
                    },
                )
            }

            Spacer(Modifier.height(20.dp))
            Text("预览与播放", Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Surface(shape = RoundedCornerShape(18.dp), color = cardColor, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Column {
                    SettingRow(
                        BrandyIcons.SouthWest,
                        "音视频返回收进悬浮窗",
                        subtitle = "仅音频、视频持续播放时收起为可操控与关闭的悬浮窗",
                        trailing = {
                            LiquidGlassSwitch(
                                checked = autoFloat,
                                onCheckedChange = { container.prefs.setAutoFloatOnBack(it) },
                            )
                        },
                    )
                    SettingRow(
                        BrandyIcons.Headphones,
                        "视频退后台继续播放音频",
                        subtitle = "退后台隐藏悬浮窗，通过媒体通知与实况胶囊继续收听",
                        trailing = {
                            LiquidGlassSwitch(
                                checked = videoBgAudio,
                                onCheckedChange = { container.prefs.setVideoBackgroundAudioEnabled(it) },
                            )
                        },
                    )
                    if (liveSupported) {
                        SettingRow(
                            BrandyIcons.BellActive,
                            "Android 16 实况通知胶囊",
                            subtitle = if (liveGranted) "已在状态栏展示后台实时播放进度（灵动岛效果）" else "需在系统设置中开启“实时更新”权限",
                            onClick = if (!liveGranted) {
                                {
                                    runCatching {
                                        context.startActivity(
                                            com.glassous.brandy.feature.preview.media.BrandyMediaNotificationManager.openLiveUpdateSettingsIntent(context),
                                        )
                                    }
                                }
                            } else null,
                            trailing = {
                                LiquidGlassSwitch(
                                    checked = liveUpdateChip,
                                    onCheckedChange = { container.prefs.setLiveUpdateMediaChipEnabled(it) },
                                )
                            },
                        )
                    }
                    SettingRow(
                        BrandyIcons.Trash,
                        "清理预览与打开缓存",
                        subtitle = "当前已占用 ${formatFileSize(cacheBytes).ifBlank { "0 B" }}（上限 300 MB 自动回收）",
                        onClick = {
                            container.previewProgress.clearAllCaches()
                            cacheBytes = container.previewProgress.totalCacheBytes()
                        },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("大文件预览确认阈值", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Surface(shape = RoundedCornerShape(18.dp), color = cardColor, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                androidx.compose.runtime.CompositionLocalProvider(LocalPageContentBackdrop provides segBackdrop) {
                    LiquidGlassSegmentedControl(
                        options = thresholdOptions,
                        selected = largeThresholdMb,
                        onSelect = { container.prefs.setLargeFileThresholdMb(it) },
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
@Composable
fun MeAboutScreen(container: AppContainer, onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var url by remember { mutableStateOf("") }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    DetailPage(title = "关于与更新", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding).padding(20.dp)) {
            Text("Brandy", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(22.dp))
            if (result.isNotBlank()) InlineNotice(result)
            error?.let { InlineNotice(it, isError = true) }
            if (url.startsWith("http")) {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { runCatching { uriHandler.openUri(url) }.onFailure { error = "没有可打开链接的应用" } }) { Text("打开下载页面") }
            }
            Spacer(Modifier.height(8.dp))
            PrimaryActionButton(if (checking) "检查中…" else "检查更新", {
                if (!checking) {
                    checking = true; error = null; result = ""
                    scope.launch {
                        try {
                            val version = container.service.version()
                            if (version.versionCode > BuildConfig.VERSION_CODE) {
                                result = "发现新版本 ${version.versionName}（${version.versionCode}）\n${version.description}"
                                url = version.downloadUrl
                            } else result = "当前已是最新版本"
                        } catch (e: ApiException) { error = e.message ?: "检查更新失败" }
                        finally { checking = false }
                    }
                }
            }, loading = false, enabled = !checking)
            Spacer(Modifier.height(24.dp))
        }
    }
}
