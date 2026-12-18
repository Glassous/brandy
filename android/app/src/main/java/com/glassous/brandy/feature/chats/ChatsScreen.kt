package com.glassous.brandy.feature.chats

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.core.realtime.ConnectionState
import com.glassous.brandy.data.local.ConversationEntity
import com.glassous.brandy.data.repository.SessionState
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.EmptyView
import com.glassous.brandy.ui.components.ErrorView
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.LoadingView
import com.glassous.brandy.ui.components.SheetAction
import com.glassous.brandy.ui.formatTime
import com.glassous.brandy.ui.previewOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private class ChatsViewModel(private val container: AppContainer) : ViewModel() {
    val account: String = container.session.accountId
    val conversations = container.chat.observeConversations(account)
    val connection = container.realtime.state
    var error by mutableStateOf<String?>(null)
        private set
    var refreshing by mutableStateOf(false)
        private set

    init { refresh() }

    fun refresh() {
        if (refreshing) return
        viewModelScope.launch {
            refreshing = true
            try {
                container.chat.refreshConversations(account)
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载失败" }
            finally { refreshing = false }
        }
    }

    fun togglePin(id: String) = viewModelScope.launch { container.chat.togglePin(account, id) }
    fun toggleMute(id: String) = viewModelScope.launch { container.chat.toggleMute(account, id) }
    fun deleteLocal(id: String) = viewModelScope.launch { container.chat.deleteLocal(account, id) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    container: AppContainer,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onOpenChat: (String, String) -> Unit,
    onOpenContacts: () -> Unit,
    onOpenSearch: () -> Unit,
    onNewGroup: () -> Unit,
    onAddFriend: () -> Unit,
) {
    val vm = appViewModel { ChatsViewModel(it) }
    val list by vm.conversations.collectAsStateWithLifecycle(initialValue = null)
    val connection by vm.connection.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var actionTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var deleting by remember { mutableStateOf<ConversationEntity?>(null) }
    var showFabSheet by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("聊天", fontWeight = FontWeight.SemiBold) },
                actions = { IconButton(onClick = onOpenSearch) { Icon(Icons.Default.Search, "搜索") } },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showFabSheet = true }) { Icon(Icons.Default.Add, "发起聊天") }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (connection == ConnectionState.Reconnecting || connection == ConnectionState.Connecting) {
                InlineNotice("正在连接消息服务…")
            }
            val refreshError = vm.error
            val data = list
            when {
                data == null && refreshError == null -> LoadingView()
                data == null && refreshError != null -> ErrorView(refreshError, vm::refresh)
                data.orEmpty().isEmpty() && refreshError != null && !vm.refreshing -> ErrorView(refreshError, vm::refresh)
                data.orEmpty().isEmpty() -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 88.dp)) {
                    item { EmptyView("还没有会话", "从联系人中找一位朋友，或者新建一个群聊", "去联系人", onOpenContacts) }
                }
                else -> {
                    val rows = data.orEmpty()
                    if (refreshError != null) InlineNotice("刷新失败：$refreshError", isError = true, onRetry = vm::refresh)
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = bottomPadding + 88.dp),
                    ) {
                        items(rows, key = { it.id }) { item ->
                            ConversationRow(
                                item = item,
                                onClick = { onOpenChat(item.kind, item.targetId) },
                                onLongClick = { actionTarget = item },
                            )
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { target ->
        ModalBottomSheet(onDismissRequest = { actionTarget = null }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                SheetAction(
                    icon = Icons.Outlined.PushPin,
                    title = if (target.pinnedAt > 0) "取消置顶" else "置顶会话",
                ) { actionTarget = null; vm.togglePin(target.id) }
                SheetAction(
                    icon = Icons.Outlined.NotificationsOff,
                    title = if (target.muted) "关闭免打扰" else "消息免打扰",
                ) { actionTarget = null; vm.toggleMute(target.id) }
                SheetAction(Icons.Outlined.DeleteOutline, "删除本地记录", danger = true) {
                    actionTarget = null
                    deleting = target
                }
            }
        }
    }
    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除本地记录") },
            text = { Text("仅删除本机上的聊天记录，服务器上的消息仍然保留；再次打开会话会重新获取历史。") },
            confirmButton = { TextButton(onClick = { vm.deleteLocal(target.id); deleting = null }) { Text("删除", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
    if (showFabSheet) {
        ModalBottomSheet(onDismissRequest = { showFabSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                SheetAction(Icons.Default.GroupAdd, "发起群聊") { showFabSheet = false; onNewGroup() }
                SheetAction(Icons.Default.PersonAdd, "添加朋友") { showFabSheet = false; onAddFriend() }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(item: ConversationEntity, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BadgedBox(
            badge = {
                if (item.unread > 0 && !item.muted) {
                    Badge { Text(if (item.unread > 99) "99+" else item.unread.toString()) }
                }
            }
        ) {
            AppAvatar(item.avatar, item.title, 52.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (item.unread > 0) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(formatTime(item.lastAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.pinnedAt > 0) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(6.dp)) {}
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    previewOf(item.lastPreview), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (item.unread > 0 && !item.muted) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.muted) Icon(Icons.Outlined.NotificationsOff, "免打扰", modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
}
