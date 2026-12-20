package com.glassous.brandy.feature.contacts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.data.model.FriendDto
import com.glassous.brandy.data.model.FriendRequestDto
import com.glassous.brandy.data.model.User
import com.glassous.brandy.navigation.BrandyOrigins
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.BrandyPageTopBar
import com.glassous.brandy.ui.components.ConfirmDialog
import com.glassous.brandy.ui.components.DangerButton
import com.glassous.brandy.ui.components.DetailPage
import com.glassous.brandy.ui.components.EmptyView
import com.glassous.brandy.ui.components.ErrorView
import com.glassous.brandy.ui.components.FloatingPrimaryActionButton
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.LoadingView
import com.glassous.brandy.ui.components.PrimaryActionButton
import com.glassous.brandy.ui.formatTime
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private class ContactsViewModel(private val container: AppContainer) : ViewModel() {
    private val account = container.session.accountId
    var friends by mutableStateOf<List<FriendDto>?>(null)
        private set
    var requestCount by mutableStateOf(0)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            container.db.cache().observeJson(account, "friends").distinctUntilChanged().collect { json ->
                if (json != null) {
                    val type = object : TypeToken<List<FriendDto>>() {}.type
                    runCatching { container.api.gson.fromJson<List<FriendDto>>(json, type) }
                        .getOrNull()?.let { friends = it }
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            try { requestCount = container.service.friendRequests().size } catch (_: ApiException) {}
            try {
                val list = container.service.friends()
                friends = list
                error = null
                container.cache.put(account, "friends", container.api.gson.toJson(list))
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载好友失败" }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    container: AppContainer,
    bottomPadding: Dp,
    onOpenFriend: (String) -> Unit,
    onOpenRequests: () -> Unit,
    onOpenAdd: () -> Unit,
    onNewGroup: () -> Unit,
) {
    val vm = appViewModel { ContactsViewModel(it) }
    val friends = vm.friends
    val error = vm.error
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var draggingLetter by remember { mutableStateOf<String?>(null) }
    val sections = remember(friends) { ContactIndex.group(friends.orEmpty()) }
    val activeLetters = remember(sections) { sections.map { it.letter }.toSet() }
    val headerIndexByLetter = remember(sections, error) {
        buildMap<String, Int> {
            var idx = if (error != null) 2 else 1
            sections.forEach { section ->
                put(section.letter, idx)
                idx += 1 + section.items.size
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refresh() }
    val topPadding = pageTopBarTopPadding(extra = 4.dp)
    PageBackdropBox(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        topBar = {
            BrandyPageTopBar(
                title = "联系人",
                onBack = null,
            )
        },
    ) {
        when {
            friends == null && error == null -> LoadingView(Modifier.padding(top = topPadding))
            friends == null && error != null -> ErrorView(error, vm::refresh, Modifier.padding(top = topPadding))
            else -> Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding + 16.dp),
                ) {
                    item(key = "shortcuts") {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SharedCardOriginContainer(origin = BrandyOrigins.ContactRequests, shape = RoundedCornerShape(16.dp)) { titleModifier ->
                                ShortcutRow(BrandyIcons.UserAdd, "新的朋友", badge = vm.requestCount.takeIf { it > 0 }, titleModifier = titleModifier) { onOpenRequests() }
                            }
                            SharedCardOriginContainer(origin = BrandyOrigins.ContactAdd, shape = RoundedCornerShape(16.dp)) { titleModifier ->
                                ShortcutRow(BrandyIcons.UserAdd, "添加朋友", titleModifier = titleModifier) { onOpenAdd() }
                            }
                            SharedCardOriginContainer(origin = BrandyOrigins.GroupNew, shape = RoundedCornerShape(16.dp)) { titleModifier ->
                                ShortcutRow(BrandyIcons.GroupAdd, "发起群聊", titleModifier = titleModifier) { onNewGroup() }
                            }
                        }
                    }
                    if (error != null) item(key = "error") { InlineNotice("刷新失败：$error", isError = true, onRetry = vm::refresh) }
                    if (sections.isEmpty()) {
                        item(key = "empty") { EmptyView("还没有好友", "搜索用户名添加朋友，或把好友拉进群聊", "添加朋友", onOpenAdd) }
                    } else {
                        sections.forEach { section ->
                            stickyHeader(key = "header_${section.letter}") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
                                        .padding(start = 20.dp, end = 36.dp, top = 10.dp, bottom = 4.dp),
                                ) {
                                    Text(
                                        text = section.letter,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            items(section.items, key = { it.id }) { friend ->
                                SharedCardOriginContainer(origin = BrandyOrigins.friend(friend.id), shape = RoundedCornerShape(16.dp)) { titleModifier ->
                                    ListItem(
                                        modifier = Modifier.padding(end = 24.dp),
                                        content = { Text(friend.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = titleModifier) },
                                        supportingContent = { if (friend.remark.isNotBlank() && friend.nickname.isNotBlank()) Text(friend.nickname) },
                                        leadingContent = { AppAvatar(friend.avatar, friend.displayName, 46.dp) },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        onClick = { onOpenFriend(friend.id) },
                                    )
                                }
                            }
                        }
                    }
                }
                if (sections.isNotEmpty()) {
                    AlphabetIndexBar(
                        letters = ContactIndex.allLetters,
                        activeLetters = activeLetters,
                        selectedLetter = draggingLetter,
                        onSelect = { letter ->
                            draggingLetter = letter
                            val target = headerIndexByLetter[letter]
                            if (target != null) {
                                scope.launch { listState.scrollToItem(target) }
                            }
                        },
                        onRelease = { draggingLetter = null },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(top = topPadding, bottom = bottomPadding + 12.dp, end = 2.dp),
                    )
                    draggingLetter?.let { letter ->
                        IndexBubbleOverlay(
                            letter = letter,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }
        }
    }
}
@Composable
private fun ShortcutRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, badge: Int? = null, titleModifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(38.dp)) {
                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(21.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Text(title, Modifier.weight(1f).then(titleModifier), style = MaterialTheme.typography.bodyLarge)
            if (badge != null) Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.error) {
                Text(badge.toString(), Modifier.padding(horizontal = 7.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onError, style = MaterialTheme.typography.labelSmall)
            }
            Icon(BrandyIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = 6.dp).size(20.dp))
        }
    }
}

private class RequestsViewModel(private val container: AppContainer) : ViewModel() {
    var items by mutableStateOf<List<FriendRequestDto>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var working by mutableStateOf("")
        private set
    init { refresh() }
    fun refresh() {
        viewModelScope.launch {
            try { items = container.service.friendRequests(); error = null }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载申请失败" }
        }
    }
    fun handle(id: String, status: String) {
        if (working.isNotBlank()) return
        viewModelScope.launch {
            working = id
            try {
                container.service.handleFriendRequest(id, status)
                items = container.service.friendRequests()
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "操作失败" }
            finally { working = "" }
        }
    }
}

@Composable
fun ContactRequestsScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = appViewModel { RequestsViewModel(it) }
    val items = vm.items
    DetailPage(title = "新的朋友", onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            vm.error?.let { err ->
                item(key = "error") { InlineNotice(err, isError = true, onRetry = vm::refresh) }
            }
            when {
                items == null -> item(key = "loading") { LoadingView(Modifier.height(240.dp)) }
                items.isEmpty() -> item(key = "empty") { EmptyView("没有新的好友申请") }
                else -> items(items, key = { it.requestId }) { req ->
                    ListItem(
                        content = { Text(req.senderNickname.ifBlank { req.senderUsername }) },
                        supportingContent = { Text("@" + req.senderUsername + " · " + formatTime(com.glassous.brandy.data.model.Times.parse(req.createdAt))) },
                        leadingContent = { AppAvatar(req.senderAvatar, req.senderNickname, 46.dp) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        trailingContent = {
                            Row {
                                TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.handle(req.requestId, "rejected") }, enabled = vm.working.isBlank()) { Text("拒绝") }
                                TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.handle(req.requestId, "accepted") }, enabled = vm.working.isBlank()) { Text("接受") }
                            }
                        },
                    )
                }
            }
        }
    }
}

private class AddFriendViewModel(private val container: AppContainer) : ViewModel() {
    var query by mutableStateOf("")
    var results by mutableStateOf<List<User>>(emptyList())
        private set
    var searched by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")

    fun search() {
        val q = query.trim()
        if (q.isEmpty() || busy) return
        viewModelScope.launch {
            busy = true
            try {
                results = container.service.searchUsers(q)
                searched = true
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "搜索失败" }
            finally { busy = false }
        }
    }

    fun add(username: String) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            notice = ""
            try {
                container.service.sendFriendRequest(username)
                notice = "已向 @$username 发送好友申请"
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "发送失败" }
            finally { busy = false }
        }
    }
}

@Composable
fun AddFriendScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = appViewModel { AddFriendViewModel(it) }
    DetailPage(title = "添加朋友", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormTextField(vm.query, { vm.query = it }, "用户名", modifier = Modifier.weight(1f))
                TextButton(shapes = ButtonDefaults.shapes(), onClick = vm::search, enabled = !vm.busy) { Text("搜索") }
            }
            Spacer(Modifier.height(8.dp))
            vm.notice.takeIf { it.isNotBlank() }?.let { InlineNotice(it) }
            vm.error?.let { InlineNotice(it, isError = true) }
            Spacer(Modifier.height(8.dp))
            Text("直接输入完整用户名发送好友申请，或先搜索再添加。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            if (vm.searched && vm.results.isEmpty()) EmptyView("没有找到用户", "请检查用户名是否完整")
            vm.results.forEach { user ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppAvatar(user.avatar, user.displayName, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(user.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text("@" + user.username, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.add(user.username) }, enabled = !vm.busy) { Text("加好友") }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            PrimaryActionButton("向 @${vm.query.trim()} 发送申请", { vm.add(vm.query.trim()) }, enabled = vm.query.isNotBlank() && !vm.busy, loading = vm.busy)
            Spacer(Modifier.height(24.dp))
        }
    }
}

private class FriendViewModel(private val container: AppContainer, private val userId: String) : ViewModel() {
    private val account = container.session.accountId
    var friend by mutableStateOf<FriendDto?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    private val cacheType = object : TypeToken<List<FriendDto>>() {}
    var loading by mutableStateOf(false)
        private set
    var missing by mutableStateOf(false)
        private set
    var fallback by mutableStateOf<FriendDto?>(null)
        private set

    fun reload() {
        if (loading || busy) return
        loading = true
        error = null
        notice = ""
        viewModelScope.launch {
            try {
                if (friend == null && !missing) {
                    friend = container.cache.get(account, "friends", cacheType)?.firstOrNull { it.id == userId }
                }
                val chatId = container.chat.conversationId("friend", userId)
                fallback = container.chat.conversation(account, chatId)?.let {
                    FriendDto(id = userId, nickname = it.title, avatar = it.avatar)
                }
                val list = container.service.friends()
                friend = list.firstOrNull { it.id == userId }
                missing = friend == null
                container.cache.put(account, "friends", container.api.gson.toJson(list))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "好友资料加载失败" }
            finally { loading = false }
        }
    }

    private suspend fun updateCachedFriend(updated: FriendDto?) {
        val list = container.cache.get(account, "friends", cacheType) ?: return
        val newList = list.mapNotNull { if (it.id == userId) updated else it }
        container.cache.put(account, "friends", container.api.gson.toJson(newList))
    }

    fun prepareChat(value: FriendDto, onDone: () -> Unit) {
        viewModelScope.launch {
            container.chat.ensureConversation(account, "friend", userId, value.displayName, value.avatar)
            onDone()
        }
    }
    fun setRemark(remark: String) {
        if (busy || loading || friend == null) return
        viewModelScope.launch {
            busy = true
            try {
                container.service.updateRemark(userId, remark.trim())
                friend = friend?.copy(remark = remark.trim())
                friend?.let {
                    container.chat.updateConversationInfo(account, "friend", userId, it.displayName, it.avatar)
                    updateCachedFriend(it)
                }
                notice = "备注已更新"
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "保存失败" }
            finally { busy = false }
        }
    }
    fun delete(onDone: () -> Unit) {
        if (busy || loading || friend == null) return
        viewModelScope.launch {
            busy = true
            try {
                container.service.deleteFriend(userId)
                friend = null
                missing = true
                updateCachedFriend(null)
                onDone()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "删除失败" }
            finally { busy = false }
        }
    }
}

@Composable
fun FriendProfileScreen(container: AppContainer, userId: String, onBack: () -> Unit, onOpenChat: (String, String) -> Unit, onDeleted: () -> Unit) {
    DetailPage(
        title = "朋友资料",
        onBack = onBack,
        edgeFeatherEnabled = false,
        includeBottomInset = false,
    ) { padding ->
        FriendProfileContent(
            container = container,
            userId = userId,
            modifier = Modifier.fillMaxSize().padding(padding),
            showHeader = true,
            showMessageButton = true,
            onOpenChat = onOpenChat,
            onDeleted = onDeleted,
        )
    }
}

@Composable
fun FriendProfileContent(
    container: AppContainer,
    userId: String,
    modifier: Modifier = Modifier,
    showHeader: Boolean = true,
    showMessageButton: Boolean = true,
    onOpenChat: (String, String) -> Unit = { _, _ -> },
    onDeleted: () -> Unit,
) {
    val vm = appViewModel(key = "friend-profile:${container.session.accountId}:$userId") { FriendViewModel(it, userId) }
    var remark by remember { mutableStateOf("") }
    var editingRemark by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(vm) { vm.reload() }
    val friend = vm.friend ?: vm.fallback
    val canEdit = vm.friend != null && !vm.loading && !vm.busy
    Column(modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp)) {
        vm.error?.let { InlineNotice(it, isError = true, onRetry = vm::reload) }
        if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
        if (friend != null && showHeader) {
            Row(Modifier.padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                AppAvatar(friend.avatar, friend.displayName, 72.dp)
                Spacer(Modifier.width(16.dp))
                Text(friend.displayName, style = MaterialTheme.typography.headlineSmallEmphasized)
            }
        }
        if (vm.missing) {
            InlineNotice("对方已不在好友列表中", onRetry = vm::reload)
        } else if (friend == null || vm.friend == null) {
            if (vm.error == null) LoadingView(Modifier.height(200.dp))
        } else {
            val count = if (showMessageButton) 3 else 2
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(0, count),
                    supportingContent = { Text("@${friend.username}") },
                ) { Text(friend.nickname.ifBlank { friend.username }) }
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(1, count),
                    enabled = canEdit,
                    leadingContent = { Icon(BrandyIcons.Edit, null) },
                    supportingContent = { Text(friend.remark.ifBlank { "未设置" }) },
                    onClick = { remark = friend.remark; editingRemark = true },
                ) { Text("备注") }
                if (showMessageButton) SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(2, count),
                    leadingContent = { Icon(BrandyIcons.Chat, null) },
                    onClick = { vm.prepareChat(friend) { onOpenChat("friend", userId) } },
                ) { Text("发消息") }
            }
            Spacer(Modifier.height(24.dp))
            DangerButton("删除好友", { confirmDelete = true }, enabled = canEdit)
            Spacer(Modifier.height(24.dp))
        }
    }
    if (editingRemark && canEdit) {
        LiquidGlassAlertDialog(
            onDismissRequest = { editingRemark = false },
            title = { Text("设置备注") },
            text = { FormTextField(remark, { remark = it }, "备注名") },
            confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.setRemark(remark); editingRemark = false }) { Text("保存") } },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { editingRemark = false }) { Text("取消") } },
        )
    }
    if (confirmDelete && canEdit) ConfirmDialog("删除好友", "删除后将无法再直接聊天，历史关系不会自动恢复。", "删除", { confirmDelete = false; vm.delete(onDeleted) }, { confirmDelete = false }, danger = true)
}

private class NewGroupViewModel(private val container: AppContainer) : ViewModel() {
    var friends by mutableStateOf<List<FriendDto>?>(null)
        private set
    val selected = mutableStateOf(setOf<String>())
    var name by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    init {
        viewModelScope.launch {
            try { friends = container.service.friends() }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载好友失败" }
        }
    }
    fun toggle(id: String) {
        selected.value = if (id in selected.value) selected.value - id else selected.value + id
    }
    fun create(onCreated: (com.glassous.brandy.data.model.GroupDto) -> Unit) {
        if (busy || selected.value.isEmpty()) return
        viewModelScope.launch {
            busy = true
            try {
                val group = container.service.createGroup(name.trim(), selected.value.toList())
                error = null
                onCreated(group)
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "创建失败" }
            finally { busy = false }
        }
    }
}

@Composable
fun NewGroupScreen(container: AppContainer, onBack: () -> Unit, onCreated: (com.glassous.brandy.data.model.GroupDto) -> Unit) {
    val vm = appViewModel { NewGroupViewModel(it) }
    val selected = vm.selected.value
    DetailPage(
        title = "发起群聊",
        onBack = onBack,
        bottomBar = {
            FloatingPrimaryActionButton(
                text = "创建群聊（${selected.size}）",
                onClick = { vm.create(onCreated) },
                enabled = selected.isNotEmpty() && !vm.busy,
                loading = vm.busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            )
        },
    ) { padding ->
        val friends = vm.friends
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 92.dp,
            ),
        ) {
            item(key = "header") {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    vm.error?.let { InlineNotice(it, isError = true) }
                    FormTextField(vm.name, { vm.name = it }, "群名称（可选）", modifier = Modifier.padding(top = 8.dp))
                    Text("选择好友", Modifier.padding(top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            when {
                friends == null -> if (vm.error == null) {
                    item(key = "loading") { LoadingView(Modifier.height(240.dp)) }
                }
                friends.isEmpty() -> item(key = "empty") { EmptyView("还没有好友", "先添加好友再发起群聊") }
                else -> items(friends, key = { it.id }) { friend ->
                    ListItem(
                        content = { Text(friend.displayName) },
                        leadingContent = { AppAvatar(friend.avatar, friend.displayName, 44.dp) },
                        trailingContent = { Checkbox(checked = friend.id in selected, onCheckedChange = { vm.toggle(friend.id) }) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        onClick = { vm.toggle(friend.id) },
                    )
                }
            }
        }
    }
}

