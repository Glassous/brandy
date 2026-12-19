package com.glassous.brandy.feature.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.data.model.AiMemberDto
import com.glassous.brandy.data.model.FriendDto
import com.glassous.brandy.data.model.GroupDto
import com.glassous.brandy.data.model.GroupLogDto
import com.glassous.brandy.data.model.User
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.ConfirmDialog
import com.glassous.brandy.ui.components.DangerButton
import com.glassous.brandy.ui.components.DetailPage
import com.glassous.brandy.ui.components.EmptyView
import com.glassous.brandy.ui.components.ErrorView
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.LoadingView
import com.glassous.brandy.ui.components.PrimaryActionButton
import com.glassous.brandy.ui.components.SettingRow
import com.glassous.glescompose.glass.LiquidGlassSwitch
import com.glassous.brandy.ui.formatFullTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private open class GroupViewModel(
    protected val container: AppContainer,
    protected val groupId: String,
    refreshOnOpen: Boolean = true,
) : ViewModel() {
    val account = container.session.accountId
    private val details = container.chat.observeGroupDetails(account, groupId)
    var group by mutableStateOf(details.value)
        private set
    var loading by mutableStateOf(group == null)
        protected set
    var error by mutableStateOf<String?>(null)
        protected set
    var notice by mutableStateOf("")
        protected set
    var busy by mutableStateOf(false)
        protected set

    private var loadJob: Job? = null

    init {
        viewModelScope.launch { details.collect { group = it } }
        load(refresh = refreshOnOpen)
    }

    fun reload() = load(refresh = true)

    private fun load(refresh: Boolean) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            loading = true
            try {
                container.chat.loadGroupDetails(account, groupId, refresh)
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载群资料失败" }
            finally { loading = false }
        }
    }

    fun act(success: String = "已保存", onDone: (() -> Unit)? = null, refresh: Boolean = true, block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                block()
                notice = success
                error = null
                if (refresh) {
                    try {
                        container.chat.loadGroupDetails(account, groupId, refresh = true)
                    } catch (e: ApiException) {
                        error = e.message ?: "刷新群资料失败"
                    }
                }
                onDone?.invoke()
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "操作失败" }
            finally { busy = false }
        }
    }

    fun isOwner(g: GroupDto? = group): Boolean = g != null && g.ownerId == account
    fun isAdmin(g: GroupDto? = group): Boolean = isOwner(g) || (g != null && account in g.admins)
}

private class GroupOverviewViewModel(c: AppContainer, id: String) : GroupViewModel(c, id, refreshOnOpen = false) {
    fun muteAll(value: Boolean) = act("群权限已更新") { container.service.muteAll(groupId, value) }
    fun leave(onDone: () -> Unit) = act("已退出群聊", onDone, refresh = false) { container.service.leaveGroup(groupId, account) }
    fun dissolve(onDone: () -> Unit) = act("群聊已解散", onDone, refresh = false) { container.service.dissolve(groupId) }
}

@Composable
fun GroupProfileScreen(groupId: String, onBack: () -> Unit, onEdit: () -> Unit) {
    val vm = appViewModel(key = "group-profile-$groupId") { GroupViewModel(it, groupId, refreshOnOpen = false) }
    val group = vm.group
    DetailPage(title = "群资料", onBack = onBack) { padding ->
        val pageModifier = Modifier.fillMaxSize().padding(padding)
        when {
            group == null && vm.error != null -> ErrorView(vm.error.orEmpty(), vm::reload, pageModifier)
            group == null -> LoadingView(pageModifier)
            else -> Column(pageModifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppAvatar(group.avatar, group.title, 72.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(group.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text("${group.members.size} 位成员", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (vm.isAdmin(group)) {
                        IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "编辑群名称") }
                    }
                }
                if (group.announcement.isNotBlank()) {
                    Spacer(Modifier.height(24.dp))
                    Text("群公告", style = MaterialTheme.typography.titleSmall)
                    Text(group.announcement, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun GroupOverviewContent(
    groupId: String,
    modifier: Modifier = Modifier,
    onOpenProfile: () -> Unit,
    onAnnouncement: () -> Unit,
    onMembers: () -> Unit,
    onInvite: () -> Unit,
    onAi: () -> Unit,
    onLogs: () -> Unit,
    onExit: () -> Unit,
) {
    val vm = appViewModel(key = "group-$groupId") { GroupOverviewViewModel(it, groupId) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmDissolve by remember { mutableStateOf(false) }
    val group = vm.group
    val error = vm.error
    val owner = vm.isOwner(group)
    val admin = vm.isAdmin(group)

    when {
        group == null && error == null && vm.loading -> LoadingView(modifier)
        group == null && error != null -> ErrorView(error, vm::reload, modifier)
        group != null -> Column(modifier.verticalScroll(rememberScrollState())) {
            if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
            if (error != null) InlineNotice(error, isError = true)
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Column {
                    SettingRow(Icons.Outlined.Info, "群资料", onClick = onOpenProfile, trailing = { Arrow() })
                    SettingRow(Icons.Outlined.Campaign, "群公告", group.announcement.ifBlank { "未设置" }, onClick = onAnnouncement, trailing = { Arrow() })
                    SettingRow(Icons.Outlined.Group, "群成员", onClick = onMembers, trailing = { Arrow() })
                    SettingRow(Icons.Outlined.PersonAdd, "邀请好友", onClick = onInvite, trailing = { Arrow() })
                    if (admin) SettingRow(Icons.Outlined.SmartToy, "AI 成员", "${group.aiMembers.size} 个", onClick = onAi, trailing = { Arrow() })
                    if (admin) SettingRow(Icons.Outlined.History, "管理日志", onClick = onLogs, trailing = { Arrow() })
                    if (owner) SettingRow(
                        Icons.Outlined.NotificationsActive, "全员禁言", "开启后仅群主和管理员可发言",
                        trailing = { LiquidGlassSwitch(checked = group.muteAll, onCheckedChange = { vm.muteAll(it) }, enabled = !vm.busy) },
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, onClick = { confirmLeave = true }) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.Logout, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(12.dp))
                        Text(if (owner) "退出群聊（将转让群主）" else "退出群聊", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (owner) Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.errorContainer, onClick = { confirmDissolve = true }) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.DeleteForever, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.width(12.dp))
                        Text("解散群聊", color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
    if (confirmLeave) ConfirmDialog("退出群聊", if (owner) "退出后群主会转让给其他成员；如果群内没有其他成员，群聊将被删除。" else "退出后将不再接收该群消息。", "退出", { confirmLeave = false; vm.leave(onExit) }, { confirmLeave = false }, danger = true)
    if (confirmDissolve) ConfirmDialog("解散群聊", "解散后群聊及其全部消息都会被删除，且无法恢复。", "解散", { confirmDissolve = false; vm.dissolve(onExit) }, { confirmDissolve = false }, danger = true)
}

@Composable
private fun Arrow() {
    Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(14.dp))
}

private class GroupEditViewModel(c: AppContainer, id: String) : GroupViewModel(c, id) {
    fun save(name: String, onDone: () -> Unit) = act("群名称已保存", onDone) { container.service.updateGroupName(groupId, name.trim()) }
    fun saveAnnouncement(text: String, onDone: () -> Unit) = act("群公告已保存", onDone) { container.service.updateAnnouncement(groupId, text.trim()) }
}

@Composable
fun GroupEditScreen(container: AppContainer, groupId: String, onBack: () -> Unit) {
    val vm = appViewModel(key = "group-edit-$groupId") { GroupEditViewModel(it, groupId) }
    var name by remember { mutableStateOf("") }
    LaunchedEffect(vm.group?.name) { if (name.isBlank()) name = vm.group?.name.orEmpty() }
    DetailPage(title = "编辑群名称", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
            vm.error?.let { InlineNotice(it, isError = true) }
            FormTextField(name, { name = it }, "群名称")
            Spacer(Modifier.height(18.dp))
            PrimaryActionButton("保存", { vm.save(name, onBack) }, enabled = name.trim().isNotEmpty() && vm.group != null, loading = vm.busy)
        }
    }
}

@Composable
fun GroupAnnouncementScreen(container: AppContainer, groupId: String, onBack: () -> Unit) {
    val vm = appViewModel(key = "group-announce-$groupId") { GroupEditViewModel(it, groupId) }
    var text by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(vm.group) {
        vm.group?.let { if (!loaded) { text = it.announcement; loaded = true } }
    }
    val admin = vm.isAdmin()
    DetailPage(title = "群公告", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
            vm.error?.let { InlineNotice(it, isError = true) }
            if (!admin) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Text(text.ifBlank { "群主或管理员还没有发布公告" }, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                FormTextField(text, { text = it }, "公告内容", singleLine = false, minLines = 6)
                Spacer(Modifier.height(18.dp))
                PrimaryActionButton("保存公告", { vm.saveAnnouncement(text, onBack) }, loading = vm.busy, enabled = vm.group != null)
            }
        }
    }
}

@Composable
fun GroupMembersScreen(container: AppContainer, groupId: String, onBack: () -> Unit, onOpenMember: (String) -> Unit) {
    val vm = appViewModel(key = "group-members-$groupId") { GroupViewModel(it, groupId) }
    val group = vm.group
    DetailPage(title = "群成员", subtitle = group?.let { "${it.members.size} 人" }.orEmpty(), onBack = onBack) { padding ->
        when {
            group == null && vm.error != null -> ErrorView(vm.error ?: "", vm::reload, Modifier.padding(padding))
            group == null -> LoadingView(Modifier.padding(padding))
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(group.members, key = { it.id }) { member ->
                    val role = when { member.id == group.ownerId -> "群主"; member.id in group.admins -> "管理员"; else -> "" }
                    ListItem(
                        headlineContent = { Text(member.displayName) },
                        supportingContent = { if (role.isNotBlank()) Text(role, color = MaterialTheme.colorScheme.primary) },
                        leadingContent = { AppAvatar(member.avatar, member.displayName, 44.dp) },
                        trailingContent = { Arrow() },
                        modifier = Modifier.clickable { onOpenMember(member.id) },
                    )
                }
            }
        }
    }
}

@Composable
fun GroupMemberScreen(container: AppContainer, groupId: String, userId: String, onBack: () -> Unit) {
    val vm = appViewModel(key = "group-member-$groupId-$userId") { GroupViewModel(it, groupId) }
    val group = vm.group
    val member = group?.members?.firstOrNull { it.id == userId }
    var confirmRemove by remember { mutableStateOf(false) }
    DetailPage(title = "成员资料", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            vm.error?.let { InlineNotice(it, isError = true) }
            if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
            if (group == null) {
                if (vm.error == null) LoadingView(Modifier.height(240.dp))
            } else if (member == null) EmptyView("该成员已不在群聊中")
            else {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppAvatar(member.avatar, member.displayName, 68.dp)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(member.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("@" + member.username, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
                val role = when { member.id == group.ownerId -> "群主"; member.id in group.admins -> "管理员"; else -> "群成员" }
                Text(role, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(18.dp))
                val manageable = vm.isAdmin(group) && member.id != vm.account && member.id != group.ownerId
                if (manageable) {
                    val muted = group.mutedMembers.containsKey(member.id)
                    val isAdminMember = member.id in group.admins
                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column {
                            SettingRow(Icons.Outlined.NotificationsActive, if (muted) "解除禁言" else "禁言该成员", onClick = {
                                if (!vm.busy) vm.act(if (muted) "已解除禁言" else "已禁言该成员") { container.service.muteMember(groupId, member.id, !muted) }
                            })
                            if (vm.isOwner(group)) SettingRow(
                                Icons.Outlined.SmartToy, if (isAdminMember) "撤销管理员" else "设为管理员",
                                onClick = {
                                    if (!vm.busy) vm.act("管理员已更新") {
                                        if (isAdminMember) container.service.removeAdmin(groupId, member.id)
                                        else container.service.addAdmin(groupId, member.id)
                                    }
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    DangerButton("移出群聊", { confirmRemove = true }, enabled = !vm.busy)
                } else if (member.id == vm.account) {
                    Text("这是你自己", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("只有群主或管理员可以管理其他成员", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (confirmRemove && member != null) ConfirmDialog("移出群聊", "确定将 ${member.displayName} 移出群聊吗？", "移出", {
        confirmRemove = false
        vm.act("成员已移出", onBack) { container.service.removeMember(groupId, userId) }
    }, { confirmRemove = false }, danger = true)
}

private class GroupInviteViewModel(c: AppContainer, id: String) : GroupViewModel(c, id) {
    var friends by mutableStateOf<List<FriendDto>?>(null)
        private set
    var added by mutableStateOf(setOf<String>())
        private set
    init {
        viewModelScope.launch {
            try { friends = container.service.friends() }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载好友失败" }
        }
    }
    fun invite(id: String) = act("好友已加入群聊", null) { container.service.addMembers(groupId, listOf(id)); added = added + id }
}

@Composable
fun GroupInviteScreen(container: AppContainer, groupId: String, onBack: () -> Unit) {
    val vm = appViewModel(key = "group-invite-$groupId") { GroupInviteViewModel(it, groupId) }
    val group = vm.group
    DetailPage(title = "邀请好友", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            vm.error?.let { InlineNotice(it, isError = true) }
            if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
            val friends = vm.friends
            when {
                friends == null && group == null -> LoadingView()
                friends == null -> LoadingView()
                friends.isEmpty() -> EmptyView("还没有好友", "添加好友后就可以邀请进群")
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    val memberIds = group?.members?.map { it.id }?.toSet().orEmpty()
                    items(friends.filter { it.id !in memberIds || it.id in vm.added }, key = { it.id }) { friend ->
                        val already = friend.id in memberIds
                        ListItem(
                            headlineContent = { Text(friend.displayName) },
                            supportingContent = { if (already) Text("已在群聊中", color = MaterialTheme.colorScheme.primary) },
                            leadingContent = { AppAvatar(friend.avatar, friend.displayName, 44.dp) },
                            trailingContent = {
                                if (!already) TextButton(onClick = { vm.invite(friend.id) }, enabled = !vm.busy) { Text("邀请") }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GroupAiScreen(container: AppContainer, groupId: String, onBack: () -> Unit, onAdd: () -> Unit, onEdit: (String) -> Unit) {
    val vm = appViewModel(key = "group-ai-$groupId") { GroupViewModel(it, groupId) }
    val group = vm.group
    DetailPage(
        title = "AI 成员", onBack = onBack,
        floatingActionButton = { if (vm.isAdmin(group)) FloatingActionButton(onClick = onAdd) { Icon(Icons.Default.Add, "添加 AI 成员") } },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            vm.error?.let { InlineNotice(it, isError = true) }
            when {
                group == null && vm.error != null -> ErrorView(vm.error ?: "", vm::reload)
                group == null -> LoadingView()
                group.aiMembers.isEmpty() -> EmptyView("还没有 AI 成员", if (vm.isAdmin(group)) "点击右下角添加，为群聊增加会聊天的伙伴" else "群里暂时没有 AI 成员")
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                    items(group.aiMembers, key = { it.id }) { ai ->
                        AiRow(ai, editable = vm.isAdmin(group)) { onEdit(ai.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiRow(ai: AiMemberDto, editable: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(ai.name) },
        supportingContent = { if (ai.personality.isNotBlank()) Text(ai.personality, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingContent = { AppAvatar(ai.avatar, ai.name, 44.dp) },
        trailingContent = { if (editable) Arrow() else Unit },
        modifier = if (editable) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

private class GroupAiEditViewModel(private val container: AppContainer, private val groupId: String, private val aiId: String?) : ViewModel() {
    var name by mutableStateOf("")
    var personality by mutableStateOf("")
    var loading by mutableStateOf(aiId != null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    init {
        if (aiId != null) viewModelScope.launch {
            try {
                val ai = container.chat.loadGroupDetails(container.session.accountId, groupId).aiMembers.firstOrNull { it.id == aiId }
                if (ai != null) { name = ai.name; personality = ai.personality } else error = "找不到该 AI 成员"
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载失败" }
            finally { loading = false }
        }
    }
    fun save(onDone: () -> Unit) {
        if (busy || name.isBlank()) return
        viewModelScope.launch {
            busy = true
            try {
                if (aiId == null) container.service.addAi(groupId, name.trim(), personality.trim())
                else container.service.updateAi(groupId, aiId, name.trim(), personality.trim())
                refreshGroup()
                error = null
                onDone()
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "保存失败" }
            finally { busy = false }
        }
    }
    fun remove(onDone: () -> Unit) {
        val id = aiId ?: return
        viewModelScope.launch {
            busy = true
            try {
                container.service.removeAi(groupId, id)
                refreshGroup()
                error = null
                onDone()
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "移除失败" }
            finally { busy = false }
        }
    }

    private suspend fun refreshGroup() {
        try {
            container.chat.loadGroupDetails(container.session.accountId, groupId, refresh = true)
        } catch (_: ApiException) {
            // The edit has already been saved. Keep the most recent group details until a refresh succeeds.
        }
    }
}

@Composable
fun GroupAiEditScreen(container: AppContainer, groupId: String, aiId: String?, onBack: () -> Unit) {
    val vm = appViewModel(key = "group-ai-edit-$groupId-${aiId ?: "new"}") { GroupAiEditViewModel(it, groupId, aiId) }
    var confirmRemove by remember { mutableStateOf(false) }
    DetailPage(title = if (aiId == null) "添加 AI 成员" else "编辑 AI 成员", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(20.dp).verticalScroll(rememberScrollState())) {
            vm.error?.let { InlineNotice(it, isError = true) }
            if (vm.loading) LoadingView(Modifier.height(240.dp))
            else {
                FormTextField(vm.name, { vm.name = it }, "名称")
                Spacer(Modifier.height(12.dp))
                FormTextField(vm.personality, { vm.personality = it }, "设定 / 性格", singleLine = false, minLines = 5)
                Spacer(Modifier.height(18.dp))
                PrimaryActionButton(if (aiId == null) "添加" else "保存", { vm.save(onBack) }, enabled = vm.name.isNotBlank(), loading = vm.busy)
                if (aiId != null) {
                    Spacer(Modifier.height(18.dp))
                    DangerButton("移除 AI 成员", { confirmRemove = true }, enabled = !vm.busy)
                }
            }
        }
    }
    if (confirmRemove) ConfirmDialog("移除 AI 成员", "移除后该 AI 不再参与群聊回复，历史消息仍会保留。", "移除", { confirmRemove = false; vm.remove(onBack) }, { confirmRemove = false }, danger = true)
}

private class GroupLogsViewModel(private val container: AppContainer, private val groupId: String) : ViewModel() {
    var logs by mutableStateOf<List<GroupLogDto>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    init { reload() }
    fun reload() {
        viewModelScope.launch {
            try { logs = container.service.groupLogs(groupId); error = null }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载日志失败" }
        }
    }
}

@Composable
fun GroupLogsScreen(container: AppContainer, groupId: String, onBack: () -> Unit) {
    val vm = appViewModel(key = "group-logs-$groupId") { GroupLogsViewModel(it, groupId) }
    DetailPage(title = "管理日志", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            vm.error?.let { InlineNotice(it, isError = true, onRetry = vm::reload) }
            val logs = vm.logs
            when {
                logs == null && vm.error == null -> LoadingView()
                logs == null -> Unit
                logs.isEmpty() -> EmptyView("暂时没有管理记录")
                else -> LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(logs, key = { it.id.ifBlank { it.createdAt + it.action + it.details } }) { log ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                            Row {
                                Text(log.operatorName.ifBlank { log.operatorNickname }.ifBlank { "管理员" }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Text(formatFullTime(com.glassous.brandy.data.model.Times.parse(log.createdAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(actionLabel(log.action), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            if (log.details.isNotBlank()) Text(log.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private fun actionLabel(action: String): String = when (action) {
    "create" -> "创建群聊"
    "rename", "update_name" -> "修改群名称"
    "update_avatar" -> "修改群头像"
    "announcement_update", "update_announcement" -> "更新群公告"
    "add_member", "add_members" -> "添加成员"
    "kick", "remove_member" -> "移出成员"
    "leave", "transfer_owner" -> "成员退出或转让群主"
    "add_admin" -> "设为管理员"
    "remove_admin" -> "撤销管理员"
    "mute_all" -> "开启全员禁言"
    "unmute_all" -> "关闭全员禁言"
    "mute_member" -> "禁言成员"
    "unmute_member" -> "解除成员禁言"
    "add_ai" -> "添加 AI 成员"
    "remove_ai" -> "移除 AI 成员"
    "update_ai" -> "修改 AI 成员"
    else -> action.ifBlank { "群管理操作" }
}
