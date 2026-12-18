package com.glassous.brandy

import android.os.Bundle
import android.os.Environment
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.WebSocket
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BrandyApp() }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BrandyApp() {
    val context = LocalContext.current
    val settings = remember(context) { context.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    var themeMode by remember { mutableStateOf(settings.getString("theme", "system") ?: "system") }
    val dark = when (themeMode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    MaterialExpressiveTheme(colorScheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context), motionScheme = MotionScheme.expressive()) {
        var token by remember { mutableStateOf(SecureSession.load(context)) }
        if (token == null) Login { value ->
            runCatching { SecureSession.save(context, value) }
            token = value
        } else MainScreen(token!!, themeMode, onThemeChange = { mode ->
            themeMode = mode
            settings.edit().putString("theme", mode).apply()
        }, onLogout = { SecureSession.clear(context); token = null })
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    BasicText(text, modifier, style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface))
}

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(28.dp)).clickable(role = Role.Button, onClick = onClick).padding(16.dp)) {
        Label(label)
    }
}

@Composable
private fun Input(value: String, onValueChange: (String) -> Unit, hint: String, password: Boolean = false) {
    val state = rememberTextFieldState(value)
    val onChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { onChange(it) } }
    LaunchedEffect(value) { if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value) }
    val modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp)).padding(16.dp)
    val style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
    val cursor = SolidColor(MaterialTheme.colorScheme.primary)
    if (password) {
        BasicSecureTextField(state = state, modifier = modifier, textStyle = style, cursorBrush = cursor,
            decorator = { inner -> Box { if (state.text.isEmpty()) Label(hint); inner() } })
    } else {
        BasicTextField(state = state, modifier = modifier, textStyle = style, cursorBrush = cursor,
            lineLimits = TextFieldLineLimits.SingleLine,
            decorator = { inner -> Box { if (state.text.isEmpty()) Label(hint); inner() } })
    }
}

@Composable
private fun Login(onLogin: (String) -> Unit) {
    var mode by remember { mutableStateOf("password") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.Center) {
        BasicText("Brandy", style = MaterialTheme.typography.displayMedium.copy(color = MaterialTheme.colorScheme.primary))
        Spacer(Modifier.height(32.dp))
        if (mode == "password" || mode == "register") {
            Input(username, { username = it }, if (mode == "register") "用户名" else "用户名或邮箱")
            Spacer(Modifier.height(12.dp))
        }
        if (mode == "register") {
            Input(nickname, { nickname = it }, "昵称")
            Spacer(Modifier.height(12.dp))
        }
        if (mode != "password") {
            Input(email, { email = it }, "邮箱")
            Spacer(Modifier.height(12.dp))
            Input(code, { code = it }, "邮箱验证码")
            Spacer(Modifier.height(12.dp))
            Action("发送验证码") {
                if (!busy) scope.launch {
                    busy = true
                    val purpose = if (mode == "register") "register" else if (mode == "reset") "reset" else "login"
                    runCatching { BrandyApi.request("/api/auth/send-code", body = JSONObject().put("email", email).put("purpose", purpose)) }
                        .onSuccess { error = "验证码已发送" }.onFailure { error = it.message ?: "发送失败" }
                    busy = false
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (mode != "code") Input(password, { password = it }, if (mode == "reset") "新密码" else "密码", password = true)
        Spacer(Modifier.height(16.dp))
        val actionText = when (mode) { "register" -> "注册"; "reset" -> "重置密码"; else -> "登录" }
        Action(if (busy) "请稍候…" else actionText) {
            if (!busy) scope.launch {
                busy = true
                error = ""
                val (path, body) = when (mode) {
                    "register" -> "/api/auth/register" to JSONObject().put("username", username).put("nickname", nickname).put("email", email).put("code", code).put("password", password)
                    "reset" -> "/api/auth/reset-password" to JSONObject().put("email", email).put("code", code).put("new_password", password)
                    "code" -> "/api/auth/login-code" to JSONObject().put("email", email).put("code", code)
                    else -> "/api/auth/login" to JSONObject().put("username", username).put("password", password)
                }
                runCatching { BrandyApi.request(path, body = body) }
                    .onSuccess {
                        if (mode == "reset") { mode = "password"; error = "密码已重置，请登录" }
                        else runCatching { JSONObject(it).getString("token") }.onSuccess(onLogin).onFailure { error = "登录响应无效" }
                    }
                    .onFailure { error = it.message ?: "请求失败" }
                busy = false
            }
        }
        if (error.isNotEmpty()) { Spacer(Modifier.height(12.dp)); Label(error) }
        Spacer(Modifier.height(16.dp))
        listOf("password" to "密码登录", "code" to "验证码登录", "register" to "注册", "reset" to "忘记密码").forEach { (value, title) ->
            if (mode != value) Label(title, Modifier.clickable { mode = value; error = "" }.padding(vertical = 8.dp))
        }
    }
}

private data class Section(val title: String, val icon: Int, val endpoint: String)
private fun isWebUrl(value: String): Boolean = runCatching {
    val uri = Uri.parse(value)
    (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrBlank()
}.getOrDefault(false)
private val sections = listOf(
    Section("聊天", R.drawable.nav_chat, "/api/chats"), Section("联系人", R.drawable.nav_contacts, "/api/friends"),
    Section("云盘", R.drawable.nav_cloud, "/api/disk/items"), Section("设置", R.drawable.nav_settings, "/api/user/profile"),
)

@Composable
private fun ProfileSettings(user: JSONObject, token: String, themeMode: String, onThemeChange: (String) -> Unit, onLogout: () -> Unit, onChanged: () -> Unit) {
    var page by remember { mutableStateOf("home") }
    var info by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var updateText by remember { mutableStateOf("") }
    var updateUrl by remember { mutableStateOf("") }
    val context = LocalContext.current
    val fields = remember(user) {
        listOf("nickname" to "昵称", "bio" to "简介", "gender" to "性别", "birthday" to "生日",
            "country" to "国家", "city" to "城市", "website" to "网站", "job" to "职业", "custom_transfer_path" to "传输路径")
    }
    val values = remember(user) { mutableStateMapOf<String, String>().apply { fields.forEach { (key, _) -> put(key, user.optString(key)) } } }
    val scope = rememberCoroutineScope()
    BackHandler(enabled = page != "home") { page = "home"; info = "" }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (page != "home") Action("返回") { page = "home"; info = "" }
        when (page) {
            "profile" -> {
                fields.forEach { (key, title) -> Input(values[key].orEmpty(), { values[key] = it }, title) }
                Action("保存资料") {
                    scope.launch {
                        val body = JSONObject().apply { fields.forEach { (key, _) -> put(key, values[key].orEmpty()) } }
                        runCatching { BrandyApi.request("/api/user/profile", token, body, "PUT") }
                            .onSuccess { info = "资料已保存"; onChanged() }.onFailure { info = it.message ?: "保存失败" }
                    }
                }
            }
            "password" -> {
                Input(first, { first = it }, "当前密码", password = true)
                Input(second, { second = it }, "新密码", password = true)
                Action("修改密码") {
                    scope.launch {
                        runCatching { BrandyApi.request("/api/user/change-password", token, JSONObject().put("old_password", first).put("new_password", second)) }
                            .onSuccess { info = "密码已修改"; first = ""; second = "" }.onFailure { info = it.message ?: "修改失败" }
                    }
                }
            }
            "vip" -> {
                Input(first, { first = it }, "邀请码")
                Action("兑换会员") {
                    scope.launch {
                        runCatching { BrandyApi.request("/api/vip/redeem", token, JSONObject().put("code", first)) }
                            .onSuccess { info = "兑换成功"; first = "" }.onFailure { info = it.message ?: "兑换失败" }
                    }
                }
            }
            "theme" -> {
                listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (mode, label) ->
                    Action(if (themeMode == mode) "$label ✓" else label) { onThemeChange(mode) }
                }
            }
            else -> {
                Label(user.optString("nickname").ifBlank { user.optString("username") })
                Action("编辑资料") { page = "profile"; info = "" }
                Action("修改密码") { page = "password"; info = ""; first = ""; second = "" }
                Action("会员兑换") { page = "vip"; info = ""; first = "" }
                Action("外观") { page = "theme"; info = "" }
                Action("检查更新") {
                    scope.launch {
                        runCatching { JSONObject(BrandyApi.get("/api/app/version", token)) }
                            .onSuccess { version ->
                                val code = version.optInt("version_code")
                                if (code > BuildConfig.VERSION_CODE) {
                                    updateText = "发现新版本 ${version.optString("version_name")}（${code}）\n${version.optString("description")}"
                                    updateUrl = version.optString("download_url")
                                } else {
                                    updateText = "当前已是最新版本（${BuildConfig.VERSION_NAME}）"
                                    updateUrl = ""
                                }
                            }
                            .onFailure { updateText = it.message ?: "检查更新失败" }
                    }
                }
                if (updateText.isNotEmpty()) Label(updateText)
                if (isWebUrl(updateUrl)) Action("打开下载页面") {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(updateUrl))) }
                        .onFailure { updateText = "没有可打开链接的应用" }
                }
                Action("退出登录", onLogout)
            }
        }
        if (info.isNotEmpty()) Label(info)
    }
}

@Composable
private fun GroupDetails(groupId: String, token: String, onBack: () -> Unit, onExit: () -> Unit) {
    var group by remember { mutableStateOf<JSONObject?>(null) }
    var friends by remember { mutableStateOf(JSONArray()) }
    var me by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var announcement by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var aiName by remember { mutableStateOf("") }
    var aiPersonality by remember { mutableStateOf("") }
    var pendingRemoval by remember { mutableStateOf("") }
    var confirmExit by remember { mutableStateOf(false) }
    var confirmDissolve by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    BackHandler { onBack() }
    LaunchedEffect(groupId, refresh) {
        runCatching { JSONObject(BrandyApi.get("/api/groups/$groupId", token)) }
            .onSuccess { group = it; name = it.optString("name"); announcement = it.optString("announcement") }
            .onFailure { info = it.message ?: "无法读取群资料" }
        runCatching { JSONArray(BrandyApi.get("/api/friends", token)) }.onSuccess { friends = it }
        runCatching { JSONObject(BrandyApi.get("/api/user/profile", token)).getString("id") }.onSuccess { me = it }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Action("返回聊天", onBack)
        if (group != null) {
            val owner = group?.optString("owner_id") == me && me.isNotBlank()
            val admins = group?.optJSONArray("admins") ?: JSONArray()
            val isAdmin = owner || (0 until admins.length()).any { admins.optString(it) == me && me.isNotBlank() }
            Input(name, { name = it }, "群名")
            Action("保存群名") {
                scope.launch {
                    runCatching { BrandyApi.request("/api/groups/$groupId", token, JSONObject().put("name", name), "PUT") }
                        .onSuccess { info = "群名已保存" }.onFailure { info = it.message ?: "保存失败" }
                }
            }
            Input(announcement, { announcement = it }, "群公告")
            Action("保存群公告") {
                scope.launch {
                    runCatching { BrandyApi.request("/api/groups/$groupId/announcement", token, JSONObject().put("announcement", announcement), "PUT") }
                        .onSuccess { info = "群公告已保存" }.onFailure { info = it.message ?: "保存失败" }
                }
            }
            if (owner) {
                val muted = group?.optBoolean("mute_all") == true
                Action(if (muted) "解除全员禁言" else "全员禁言") {
                    scope.launch {
                        runCatching { BrandyApi.request("/api/groups/$groupId/mute-all", token, JSONObject().put("mute_all", !muted)) }
                            .onSuccess { info = "群权限已更新"; refresh++ }.onFailure { info = it.message ?: "操作失败" }
                    }
                }
            }
            Label("群成员")
            val members = group?.optJSONArray("members") ?: JSONArray()
            for (index in 0 until members.length()) {
                val member = members.optJSONObject(index) ?: continue
                val memberId = member.optString("id")
                Label(member.optString("nickname").ifBlank { member.optString("username") })
                if (isAdmin && memberId != me && memberId != group?.optString("owner_id")) {
                    val mutedMember = group?.optJSONObject("muted_members")?.has(memberId) == true
                    Action(if (mutedMember) "解除该成员禁言" else "禁言该成员") {
                        scope.launch {
                            runCatching { BrandyApi.request("/api/groups/$groupId/mute-member", token, JSONObject().put("user_id", memberId).put("mute", !mutedMember)) }
                                .onSuccess { info = "成员权限已更新"; refresh++ }.onFailure { info = it.message ?: "操作失败" }
                        }
                    }
                    Action(if (pendingRemoval == memberId) "确认移除该成员" else "移除该成员") {
                        if (pendingRemoval != memberId) pendingRemoval = memberId else scope.launch {
                            runCatching { BrandyApi.request("/api/groups/$groupId/members/$memberId", token, method = "DELETE") }
                                .onSuccess { info = "成员已移除"; pendingRemoval = ""; refresh++ }.onFailure { info = it.message ?: "移除失败" }
                        }
                    }
                    if (owner) {
                        val memberAdmin = (0 until admins.length()).any { admins.optString(it) == memberId }
                        Action(if (memberAdmin) "撤销管理员" else "设为管理员") {
                            scope.launch {
                                val path = if (memberAdmin) "/api/groups/$groupId/admins/$memberId" else "/api/groups/$groupId/admins"
                                runCatching {
                                    if (memberAdmin) BrandyApi.request(path, token, method = "DELETE")
                                    else BrandyApi.request(path, token, JSONObject().put("user_id", memberId))
                                }.onSuccess { info = "管理员已更新"; refresh++ }.onFailure { info = it.message ?: "操作失败" }
                            }
                        }
                    }
                }
            }
            Label("邀请好友")
            val memberIds = (0 until members.length()).mapNotNull { members.optJSONObject(it)?.optString("id") }.toSet()
            for (index in 0 until friends.length()) {
                val friend = friends.optJSONObject(index) ?: continue
                val id = friend.optString("id")
                if (id !in memberIds) Action("邀请 ${friend.optString("nickname").ifBlank { friend.optString("username") }}") {
                    scope.launch {
                        runCatching { BrandyApi.request("/api/groups/$groupId/members", token, JSONObject().put("members", JSONArray().put(id))) }
                            .onSuccess { info = "好友已加入"; refresh++ }.onFailure { info = it.message ?: "邀请失败" }
                    }
                }
            }
            if (isAdmin) {
                Label("AI 成员")
                val aiMembers = group?.optJSONArray("ai_members") ?: JSONArray()
                for (index in 0 until aiMembers.length()) {
                    val ai = aiMembers.optJSONObject(index) ?: continue
                    Label(ai.optString("name"))
                    val aiId = ai.optString("id")
                    Action(if (pendingRemoval == aiId) "确认移除 AI 成员" else "移除 AI 成员") {
                        if (pendingRemoval != aiId) pendingRemoval = aiId else scope.launch {
                            runCatching { BrandyApi.request("/api/groups/$groupId/ai-members/$aiId", token, method = "DELETE") }
                                .onSuccess { info = "AI 成员已移除"; pendingRemoval = ""; refresh++ }.onFailure { info = it.message ?: "操作失败" }
                        }
                    }
                }
                Input(aiName, { aiName = it }, "AI 名称")
                Input(aiPersonality, { aiPersonality = it }, "AI 设定")
                Action("添加 AI 成员") {
                    if (aiName.isNotBlank()) scope.launch {
                        runCatching { BrandyApi.request("/api/groups/$groupId/ai-members", token, JSONObject().put("name", aiName).put("personality", aiPersonality)) }
                            .onSuccess { info = "AI 成员已添加"; aiName = ""; aiPersonality = ""; refresh++ }.onFailure { info = it.message ?: "添加失败" }
                    }
                }
            }
            if (me.isNotBlank()) {
                if (owner && confirmExit) Label("退出后会转让群主；如果群内没有其他成员，群聊将被删除。")
                Action(if (confirmExit) "确认退出群聊" else "退出群聊") {
                    if (!confirmExit) confirmExit = true else scope.launch {
                        runCatching { BrandyApi.request("/api/groups/$groupId/members/$me", token, method = "DELETE") }
                            .onSuccess { onExit() }.onFailure { info = it.message ?: "退出失败" }
                    }
                }
            }
            if (owner) {
                if (confirmDissolve) Label("解散后群聊及其消息将被删除。")
                Action(if (confirmDissolve) "确认解散群聊" else "解散群聊") {
                    if (!confirmDissolve) confirmDissolve = true else scope.launch {
                        runCatching { BrandyApi.request("/api/groups/$groupId/dissolve", token, method = "DELETE") }
                            .onSuccess { onExit() }.onFailure { info = it.message ?: "解散失败" }
                    }
                }
            }
        } else if (info.isEmpty()) Label("加载中…")
        if (info.isNotEmpty()) Label(info)
    }
}

@Composable
private fun FolderDestinationPicker(token: String, item: JSONObject, operation: String, onCancel: () -> Unit, onComplete: () -> Unit) {
    var path by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var folders by remember { mutableStateOf(JSONArray()) }
    var info by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler { if (path.isEmpty()) onCancel() else path = path.dropLast(1) }
    LaunchedEffect(path) {
        val endpoint = if (path.isEmpty()) "/api/disk/items" else "/api/disk/items?parent_id=${path.last().first}"
        runCatching { JSONArray(BrandyApi.get(endpoint, token)) }.onSuccess { folders = it }.onFailure { info = it.message ?: "加载文件夹失败" }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Action(if (path.isEmpty()) "取消" else "返回上一级") { if (path.isEmpty()) onCancel() else path = path.dropLast(1) }
        Label("目标：" + (if (path.isEmpty()) "云盘根目录" else path.joinToString(" / ") { it.second }))
        Action(if (busy) "处理中…" else if (operation == "move") "移动到这里" else "复制到这里") {
            if (!busy) scope.launch {
                busy = true
                val body = JSONObject().put("item_ids", JSONArray().put(item.optString("id"))).put("target_parent_id", path.lastOrNull()?.first ?: "root")
                runCatching { BrandyApi.request("/api/disk/items/$operation", token, body) }
                    .onSuccess { onComplete() }.onFailure { info = it.message ?: "操作失败" }
                busy = false
            }
        }
        for (index in 0 until folders.length()) {
            val folder = folders.optJSONObject(index) ?: continue
            if (folder.optString("type") == "folder" && folder.optString("id") != item.optString("id")) {
                Action(folder.optString("name")) { path = path + (folder.optString("id") to folder.optString("name")) }
            }
        }
        if (info.isNotEmpty()) Label(info)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainScreen(token: String, themeMode: String, onThemeChange: (String) -> Unit, onLogout: () -> Unit) {
    var selected by remember { mutableIntStateOf(0) }
    var content by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var folderPath by remember { mutableStateOf(listOf<String>()) }
    var chat by remember { mutableStateOf<JSONObject?>(null) }
    var groupDetails by remember { mutableStateOf(false) }
    var file by remember { mutableStateOf<JSONObject?>(null) }
    var fileOperation by remember { mutableStateOf<String?>(null) }
    var shareFriends by remember { mutableStateOf(false) }
    var fileFriends by remember { mutableStateOf(JSONArray()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var socket by remember { mutableStateOf<WebSocket?>(null) }
    var reconnect by remember { mutableIntStateOf(0) }
    var reconnectAttempts by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var actionInput by remember { mutableStateOf("") }
    var transferUrl by remember { mutableStateOf("") }
    var transferTaskId by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf("") }
    var requests by remember { mutableStateOf(false) }
    var trash by remember { mutableStateOf(false) }
    var shares by remember { mutableStateOf(false) }
    var shareCode by remember { mutableStateOf("") }
    var confirmClearTrash by remember { mutableStateOf(false) }
    var trashDeleteId by remember { mutableStateOf("") }
    var groupMode by remember { mutableStateOf(false) }
    val groupMembers = remember { mutableStateListOf<String>() }
    var groupName by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var uploading by remember { mutableStateOf(false) }
    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !uploading) scope.launch {
            uploading = true
            notice = "正在上传…"
            runCatching { CosUpload.upload(context, uri, token, folderPath.lastOrNull() ?: "root") }
                .onSuccess { notice = "上传完成"; revision++ }
                .onFailure { notice = it.message ?: "上传失败" }
            uploading = false
        }
    }
    val chatFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = chat
        if (uri != null && target != null && !uploading) scope.launch {
            uploading = true
            notice = "正在上传聊天文件…"
            runCatching { CosUpload.upload(context, uri, token, "root", chat = true) }
                .onSuccess { uploaded ->
                    val kind = when { uploaded.mime.startsWith("image/") -> "image"; uploaded.mime.startsWith("video/") -> "video"; uploaded.mime.startsWith("audio/") -> "audio"; else -> "file" }
                    val content = JSONObject().put("type", "chat_file").put("file_name", uploaded.name).put("file_size", uploaded.size)
                        .put("file_type", kind).put("url", uploaded.url).put("cos_key", uploaded.key).toString()
                    val payload = JSONObject().put("content", content)
                    if (target.optBoolean("is_group")) payload.put("group_id", target.optString("group_id")) else payload.put("receiver_id", target.optString("friend_id"))
                    notice = if (socket?.send(JSONObject().put("event", "message").put("data", payload).toString()) == true) "文件已发送" else "文件已上传，但连接不可用；消息未发送"
                    revision++
                }.onFailure { notice = it.message ?: "上传失败" }
            uploading = false
        }
    }
    val selectedChat = chat
    val selectedFile = file
    LaunchedEffect(shareFriends, selectedFile) {
        if (shareFriends && selectedFile != null) runCatching { JSONArray(BrandyApi.get("/api/friends", token)) }
            .onSuccess { fileFriends = it }.onFailure { notice = it.message ?: "无法加载好友" }
    }
    BackHandler(enabled = selectedFile != null || selectedChat != null || (selected == 2 && shares) || (selected == 2 && folderPath.isNotEmpty())) {
        if (file != null) file = null else if (chat != null) chat = null else if (shares) shares = false else folderPath = folderPath.dropLast(1)
    }
    DisposableEffect(token, reconnect) {
        val connection = BrandyApi.socket(token,
            onConnected = { opened -> if (socket === opened) { reconnectAttempts = 0; if (notice == "连接已断开，正在重连…") notice = ""; revision++ } },
            onEvent = { revision++ },
            onDisconnected = { closed ->
                if (socket === closed) {
                    socket = null
                    notice = "连接已断开，正在重连…"
                    val waitMillis = minOf(30_000L, 1_000L shl minOf(reconnectAttempts, 5))
                    reconnectAttempts++
                    scope.launch { delay(waitMillis); reconnect++ }
                }
            })
        socket = connection
        onDispose { if (socket === connection) socket = null; connection.close(1000, "") }
    }
    LaunchedEffect(transferTaskId) {
        val id = transferTaskId ?: return@LaunchedEffect
        while (isActive) {
            val result = runCatching { JSONObject(BrandyApi.get("/api/disk/url-transfer/status/$id", token)) }
            if (result.isFailure) { notice = result.exceptionOrNull()?.message ?: "读取任务状态失败"; break }
            val task = result.getOrThrow()
            when (task.optString("status")) {
                "completed" -> { notice = "离线下载完成"; revision++; break }
                "error" -> { notice = task.optString("error_message").ifBlank { "离线下载失败" }; break }
                else -> notice = "离线下载中 ${task.optInt("progress")}%"
            }
            delay(2000)
        }
    }
    LaunchedEffect(selected, token, folderPath, selectedChat, requests, trash, shares, revision) {
        content = ""
        error = ""
        val endpoint = if (selectedChat != null) {
            if (selectedChat.optBoolean("is_group")) "/api/groups/${selectedChat.optString("group_id")}/messages"
            else "/api/chats/${selectedChat.optString("friend_id")}/messages"
        } else if (selected == 1 && requests) "/api/friends/requests"
        else if (selected == 2 && shares) "/api/disk/share/mine"
        else if (selected == 2 && trash) "/api/disk/trash"
        else if (selected == 2 && folderPath.isNotEmpty()) "/api/disk/items?parent_id=${folderPath.last()}"
        else sections[selected].endpoint
        runCatching { BrandyApi.get(endpoint, token) }
            .onSuccess { content = it }.onFailure { error = it.message ?: "加载失败" }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding().imePadding()) {
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(24.dp))
            BasicText(if (selectedChat == null) sections[selected].title else selectedChat.optString("group_name").ifBlank { selectedChat.optString("friend_name") }, style = MaterialTheme.typography.headlineLarge.copy(color = MaterialTheme.colorScheme.onSurface))
            Spacer(Modifier.height(16.dp))
            if (!groupDetails && fileOperation == null && (selectedFile != null || selectedChat != null || (selected == 2 && folderPath.isNotEmpty()))) {
                Action("返回") { if (file != null) file = null else if (chat != null) chat = null else folderPath = folderPath.dropLast(1) }
                Spacer(Modifier.height(12.dp))
            }
            if (selectedChat?.optBoolean("is_group") == true && !groupDetails) {
                Action("群资料") { groupDetails = true }
                Spacer(Modifier.height(8.dp))
            }
            if (selectedFile == null && selectedChat == null && (selected == 1 || selected == 2)) {
                if (selected == 2) {
                    Action(if (trash) "返回云盘" else "回收站") { trash = !trash; shares = false; confirmClearTrash = false; notice = "" }
                    Spacer(Modifier.height(8.dp))
                    if (!trash) {
                        Action(if (uploading) "上传中…" else "选择文件上传") { if (!uploading) uploadPicker.launch(arrayOf("*/*")) }
                        Spacer(Modifier.height(8.dp))
                        Action(if (shares) "返回云盘列表" else "我的分享") { shares = !shares; shareCode = ""; notice = "" }
                        Spacer(Modifier.height(8.dp))
                    } else {
                        Action(if (confirmClearTrash) "确认清空回收站" else "清空回收站") {
                            if (!confirmClearTrash) confirmClearTrash = true else scope.launch {
                                runCatching { BrandyApi.request("/api/disk/trash/clear", token, JSONObject()) }
                                    .onSuccess { notice = "回收站已清空"; confirmClearTrash = false; revision++ }
                                    .onFailure { notice = it.message ?: "清空失败" }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                if (!trash && !shares) {
                Input(actionInput, { actionInput = it }, if (selected == 1) "好友用户名" else "新文件夹名称")
                Spacer(Modifier.height(8.dp))
                Action(if (selected == 1) "发送好友请求" else "创建文件夹") {
                    if (actionInput.isNotBlank()) scope.launch {
                        val endpoint = if (selected == 1) "/api/friends/request" else "/api/disk/folders"
                        val body = if (selected == 1) JSONObject().put("username", actionInput)
                        else JSONObject().put("name", actionInput).put("parent_id", folderPath.lastOrNull() ?: "root")
                        runCatching { BrandyApi.request(endpoint, token, body) }
                            .onSuccess { notice = "操作成功"; actionInput = ""; revision++ }
                            .onFailure { notice = it.message ?: "操作失败" }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (selected == 1) {
                    Action(if (requests) "查看联系人" else "查看好友请求") { requests = !requests }
                    Spacer(Modifier.height(8.dp))
                    if (!requests) {
                        Action(if (groupMode) "取消创建群聊" else "创建群聊") { groupMode = !groupMode; groupMembers.clear() }
                        Spacer(Modifier.height(8.dp))
                        if (groupMode) {
                            Input(groupName, { groupName = it }, "群名（可选）")
                            Spacer(Modifier.height(8.dp))
                            Action("创建群聊（已选 ${groupMembers.size} 人）") {
                                if (groupMembers.isNotEmpty()) scope.launch {
                                    val body = JSONObject().put("name", groupName).put("members", JSONArray(groupMembers.toList()))
                                    runCatching { BrandyApi.request("/api/groups", token, body) }
                                        .onSuccess { notice = "群聊已创建"; groupMode = false; groupMembers.clear(); groupName = ""; revision++ }
                                        .onFailure { notice = it.message ?: "创建群聊失败" }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                } else {
                    Input(transferUrl, { transferUrl = it }, "离线下载链接")
                    Spacer(Modifier.height(8.dp))
                    Action("开始离线下载") {
                        if (transferUrl.isNotBlank()) scope.launch {
                            runCatching { JSONObject(BrandyApi.request("/api/disk/url-transfer", token, JSONObject().put("url", transferUrl).put("parent_id", folderPath.lastOrNull() ?: "root"))) }
                                .onSuccess { task -> notice = "离线下载任务已创建"; transferTaskId = task.optString("task_id").takeIf { it.isNotBlank() }; transferUrl = "" }
                                .onFailure { notice = it.message ?: "创建下载任务失败" }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Input(shareCode, { shareCode = it }, "分享链接或分享码")
                    Spacer(Modifier.height(8.dp))
                    Action("转存分享内容") {
                        val raw = shareCode.trim().substringBefore("?").substringBefore("#")
                        val code = (if (raw.contains("/s/")) raw.substringAfterLast("/s/") else raw).trim().trim('/')
                        if (code.isNotBlank()) scope.launch {
                            notice = "正在转存分享…"
                            runCatching {
                                val info = JSONObject(BrandyApi.get("/api/share/$code", token))
                                val itemId = info.optString("item_id")
                                require(itemId.isNotBlank()) { "分享内容无效" }
                                BrandyApi.request("/api/disk/share/$code/transfer", token, JSONObject()
                                    .put("item_ids", JSONArray().put(itemId))
                                    .put("target_parent_id", folderPath.lastOrNull() ?: "root"))
                            }.onSuccess { notice = "分享内容已转存到当前目录"; shareCode = ""; revision++ }
                                .onFailure { notice = it.message ?: "转存失败" }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                }
                if (notice.isNotEmpty()) { Label(notice); Spacer(Modifier.height(8.dp)) }
            }
            when {
                groupDetails && selectedChat != null -> GroupDetails(selectedChat.optString("group_id"), token,
                    onBack = { groupDetails = false; revision++ }, onExit = { groupDetails = false; chat = null; revision++ })
                selectedFile != null && fileOperation != null -> FolderDestinationPicker(token, selectedFile, fileOperation!!, { fileOperation = null }) { fileOperation = null; file = null; revision++ }
                selectedFile != null -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Label(selectedFile.optString("name"))
                    Spacer(Modifier.height(12.dp))
                    if (selectedFile.optString("type") != "folder") {
                    Action("打开文件") {
                        val url = selectedFile.optString("url")
                        if (isWebUrl(url)) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            .onFailure { notice = "没有可打开此文件的应用" }
                        else notice = "文件地址不可用"
                    }
                    Spacer(Modifier.height(8.dp))
                    Action("下载到设备") {
                        val url = selectedFile.optString("url")
                        if (!isWebUrl(url)) notice = "文件地址不可用" else runCatching {
                            val filename = selectedFile.optString("name").replace(Regex("[\\\\/\\u0000-\\u001F]"), "_")
                            val request = DownloadManager.Request(Uri.parse(url)).setTitle(filename)
                                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
                            (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                        }.onSuccess { notice = "已加入系统下载" }.onFailure { notice = it.message ?: "下载失败" }
                    }
                    Spacer(Modifier.height(8.dp))
                    }
                    Input(actionInput, { actionInput = it }, "新文件名")
                    Spacer(Modifier.height(8.dp))
                    Action("重命名") {
                        if (actionInput.isNotBlank()) scope.launch {
                            runCatching { BrandyApi.request("/api/disk/items/${selectedFile.optString("id")}", token, JSONObject().put("name", actionInput), "PUT") }
                                .onSuccess { file = null; actionInput = ""; revision++ }.onFailure { notice = it.message ?: "重命名失败" }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Action("复制分享链接") {
                        scope.launch {
                            runCatching { JSONObject(BrandyApi.request("/api/disk/share/create", token, JSONObject().put("item_id", selectedFile.optString("id")))) }
                                .onSuccess { share ->
                                    val code = share.optJSONObject("share")?.optString("code").orEmpty()
                                    if (code.isNotBlank()) {
                                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("分享链接", "https://brandy.glassous.top/s/$code"))
                                        notice = "链接已复制"
                                    } else notice = "分享响应无效"
                                }.onFailure { notice = it.message ?: "分享失败" }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Action(if (shareFriends) "收起好友列表" else "发送给好友") { shareFriends = !shareFriends }
                    if (shareFriends) {
                        for (index in 0 until fileFriends.length()) {
                            val friend = fileFriends.optJSONObject(index) ?: continue
                            val friendName = friend.optString("remark").ifBlank { friend.optString("nickname").ifBlank { friend.optString("username") } }
                            Action("发送给 $friendName") {
                                scope.launch {
                                    runCatching { BrandyApi.request("/api/disk/share/friend", token, JSONObject().put("item_id", selectedFile.optString("id")).put("friend_id", friend.optString("id"))) }
                                        .onSuccess { notice = "已发送"; shareFriends = false }.onFailure { notice = it.message ?: "发送失败" }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Action("移动到…") { fileOperation = "move" }
                    Spacer(Modifier.height(8.dp))
                    Action("复制到…") { fileOperation = "copy" }
                    Spacer(Modifier.height(8.dp))
                    Action(if (confirmDelete) "确认移到回收站" else "移到回收站") {
                        if (!confirmDelete) confirmDelete = true else scope.launch {
                            runCatching { BrandyApi.request("/api/disk/items/${selectedFile.optString("id")}", token, method = "DELETE") }
                                .onSuccess { file = null; confirmDelete = false; revision++ }.onFailure { notice = it.message ?: "删除失败" }
                        }
                    }
                    if (notice.isNotEmpty()) Label(notice)
                }
                error.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label(error)
                    Action("重试") { revision++ }
                    Action("退出登录", onLogout)
                }
                content.isEmpty() -> Label("加载中…")
                selected == 3 -> {
                    val user = remember(content) { runCatching { JSONObject(content) }.getOrNull() }
                    if (user != null) ProfileSettings(user, token, themeMode, onThemeChange, onLogout) { revision++ } else Label("资料加载失败")
                }
                else -> {
                    val entries = remember(content) {
                        (if (selected == 2 && trash) runCatching { JSONObject(content).getJSONArray("items") }.getOrElse { JSONArray() }
                        else runCatching { JSONArray(content) }.getOrElse { JSONArray() }).let { array ->
                            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
                        }
                    }
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(entries) { item ->
                            val messageContent = if (selectedChat != null) item.optString("content") else ""
                            val media = if (messageContent.startsWith("{")) runCatching { JSONObject(messageContent) }.getOrNull() else null
                            val mediaUrl = media?.takeIf { it.optString("type") == "chat_file" }?.optString("url").orEmpty()
                            val title = when {
                                selectedChat != null && item.optBoolean("is_recalled") -> "消息已撤回"
                                selectedChat != null && media != null -> when (media.optString("type")) {
                                    "chat_file" -> media.optString("file_name").ifBlank { "[文件]" }
                                    "file_share" -> "[文件分享] " + media.optString("file_name")
                                    "chat_bundle" -> "[文件合集]"
                                    else -> messageContent
                                }
                                selectedChat != null -> messageContent.ifBlank { "[空消息]" }
                                item.optBoolean("is_recalled") -> "消息已撤回"
                                else -> listOf("friend_remark", "friend_name", "group_name", "sender_name", "nickname", "name", "username", "content", "last_message").firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() } } ?: "—"
                            }
                            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp)).padding(16.dp)) {
                                Label(title, Modifier.clickable(enabled = (isWebUrl(mediaUrl) && selectedChat != null) || (selectedChat == null && !trash && !shares && (selected == 0 || (selected == 1 && !requests) || selected == 2))) {
                                    if (selectedChat != null && isWebUrl(mediaUrl)) {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(mediaUrl))) }.onFailure { notice = "没有可打开此文件的应用" }
                                    } else {
                                    when (selected) {
                                        0 -> chat = item
                                        1 -> if (groupMode) {
                                            val id = item.optString("id")
                                            if (groupMembers.contains(id)) groupMembers.remove(id) else groupMembers.add(id)
                                        } else chat = JSONObject().put("friend_id", item.optString("id")).put("friend_name", title)
                                        2 -> if (item.optString("type") == "folder") folderPath = folderPath + item.optString("id") else { file = item; actionInput = ""; notice = ""; confirmDelete = false; shareFriends = false }
                                    }
                                    }
                                }.fillMaxWidth())
                                if (selectedChat?.optBoolean("is_group") == true && !item.optBoolean("is_recalled")) {
                                    val senderLabel = item.optString("sender_name").ifBlank { item.optString("sender_nickname") }
                                    if (senderLabel.isNotBlank()) Label(senderLabel)
                                }
                                if (selectedChat != null && item.optBoolean("is_edited")) Label("已编辑")
                                if (selectedChat == null && selected == 2 && !trash && !shares && item.optString("type") == "folder") {
                                    Label("更多操作", Modifier.clickable { file = item; actionInput = ""; notice = ""; confirmDelete = false; shareFriends = false }.padding(vertical = 8.dp))
                                }
                                if (selected == 1 && groupMode && !requests && groupMembers.contains(item.optString("id"))) Label("已选择")
                                if (selected == 2 && shares) {
                                    Spacer(Modifier.height(8.dp))
                                    Label("分享码：" + item.optString("code") + " · " + if (item.optString("type") == "folder") "文件夹" else "文件")
                                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                        Label("复制链接", Modifier.clickable {
                                            val code = item.optString("code")
                                            if (code.isNotBlank()) {
                                                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("分享链接", "https://brandy.glassous.top/s/$code"))
                                                notice = "链接已复制"
                                            }
                                        }.padding(vertical = 8.dp))
                                        Label("取消分享", Modifier.clickable {
                                            scope.launch {
                                                runCatching { BrandyApi.request("/api/disk/share/${item.optString("id")}", token, method = "DELETE") }
                                                    .onSuccess { notice = "分享已取消"; revision++ }.onFailure { notice = it.message ?: "取消失败" }
                                            }
                                        }.padding(vertical = 8.dp))
                                    }
                                }
                                if (selected == 2 && trash) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                        Label("恢复", Modifier.clickable {
                                            scope.launch {
                                                runCatching { BrandyApi.request("/api/disk/trash/${item.optString("id")}/restore", token, JSONObject()) }
                                                    .onSuccess { revision++ }.onFailure { notice = it.message ?: "恢复失败" }
                                            }
                                        }.padding(vertical = 8.dp))
                                        Label(if (trashDeleteId == item.optString("id")) "确认彻底删除" else "彻底删除", Modifier.clickable {
                                            val id = item.optString("id")
                                            if (trashDeleteId != id) trashDeleteId = id else scope.launch {
                                                runCatching { BrandyApi.request("/api/disk/trash/$id", token, method = "DELETE") }
                                                    .onSuccess { trashDeleteId = ""; notice = "已彻底删除"; revision++ }.onFailure { notice = it.message ?: "删除失败" }
                                            }
                                        }.padding(vertical = 8.dp))
                                    }
                                }
                                if (selected == 1 && requests && selectedChat == null) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                        listOf("accepted" to "接受", "rejected" to "拒绝").forEach { (status, label) ->
                                            Label(label, Modifier.clickable {
                                                scope.launch {
                                                    runCatching { BrandyApi.request("/api/friends/requests/${item.optString("request_id")}", token, JSONObject().put("status", status), "PUT") }
                                                        .onSuccess { revision++ }.onFailure { notice = it.message ?: "操作失败" }
                                                }
                                            }.padding(vertical = 8.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (selectedChat != null) {
                        if (notice.isNotEmpty()) Label(notice)
                        Action(if (uploading) "上传中…" else "发送文件") { if (!uploading) chatFilePicker.launch(arrayOf("*/*")) }
                        Spacer(Modifier.height(8.dp))
                        Input(draft, { draft = it }, "输入消息")
                        Spacer(Modifier.height(8.dp))
                        Action("发送") {
                            val payload = JSONObject().put("content", draft)
                            if (selectedChat.optBoolean("is_group")) payload.put("group_id", selectedChat.optString("group_id"))
                            else payload.put("receiver_id", selectedChat.optString("friend_id"))
                            if (draft.isNotBlank() && socket?.send(JSONObject().put("event", "message").put("data", payload).toString()) == true) draft = ""
                            else if (draft.isNotBlank()) error = "连接不可用，消息未发送"
                        }
                    }
                }
            }
        }
        ShortNavigationBar {
            sections.forEachIndexed { index, section ->
                ShortNavigationBarItem(selected = selected == index, onClick = { selected = index; chat = null; groupDetails = false; file = null; fileOperation = null; shareFriends = false; folderPath = emptyList(); requests = false; trash = false; shares = false; shareCode = ""; confirmClearTrash = false; trashDeleteId = ""; groupMode = false; groupMembers.clear(); notice = ""; actionInput = ""; transferUrl = "" },
                    icon = { Image(painterResource(section.icon), contentDescription = null, modifier = Modifier.size(24.dp), colorFilter = ColorFilter.tint(LocalContentColor.current)) }, label = { Label(section.title) })
            }
        }
    }
}
