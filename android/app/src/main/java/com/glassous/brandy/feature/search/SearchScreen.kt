package com.glassous.brandy.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.glassous.brandy.data.local.ConversationEntity
import com.glassous.brandy.data.model.SearchResultDto
import com.glassous.brandy.data.model.User
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.DetailPage
import com.glassous.brandy.ui.components.EmptyView
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.formatTime
import com.glassous.brandy.ui.previewOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private class SearchViewModel(private val container: AppContainer) : ViewModel() {
    private val account = container.session.accountId
    val conversations = container.chat.observeConversations(account).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    var query by mutableStateOf("")
    var messages by mutableStateOf<List<SearchResultDto>?>(null)
        private set
    var users by mutableStateOf<List<User>>(emptyList())
        private set
    var friends by mutableStateOf<List<com.glassous.brandy.data.model.FriendDto>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    fun search() {
        val q = query.trim()
        if (q.isEmpty() || searching) return
        viewModelScope.launch {
            searching = true
            error = null
            try {
                messages = container.service.searchMessages(q)
                users = container.service.searchUsers(q)
                friends = container.service.friends()
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "搜索失败" }
            finally { searching = false }
        }
    }
    fun prepare(kind: String, id: String, title: String, avatar: String, onDone: () -> Unit) {
        viewModelScope.launch {
            container.chat.ensureConversation(account, kind, id, title, avatar)
            onDone()
        }
    }
}

@Composable
fun SearchScreen(container: AppContainer, onBack: () -> Unit, onOpenChat: (String, String) -> Unit, onOpenFriend: (String) -> Unit) {
    val vm = appViewModel { SearchViewModel(it) }
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val q = vm.query.trim()
    val local = if (q.isEmpty()) emptyList() else conversations.filter { it.title.contains(q, true) || previewOf(it.lastPreview).contains(q, true) }
    val friendIds = vm.friends.map { it.id }.toSet()
    DetailPage(title = "搜索", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                FormTextField(vm.query, { vm.query = it }, "搜索会话、消息或用户", modifier = Modifier.weight(1f))
                TextButton(onClick = vm::search, enabled = q.isNotEmpty() && !vm.searching) { Text(if (vm.searching) "搜索中" else "搜索") }
            }
            vm.error?.let { InlineNotice(it, isError = true, onRetry = vm::search) }
            val messages = vm.messages
            if (q.isEmpty()) {
                EmptyView("搜索聊天记录", "输入关键词，查找本机会话、服务器消息和用户")
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (local.isNotEmpty()) {
                    item { Section("会话") }
                    items(local, key = { "conv-" + it.id }) { conv ->
                        ConversationResult(conv) { onOpenChat(conv.kind, conv.targetId) }
                    }
                }
                if (messages != null) {
                    if (messages.isNotEmpty()) {
                        item { Section("消息") }
                        items(messages, key = { "msg-" + it.id }) { result ->
                            ListItem(
                                headlineContent = { Text(result.chatName.ifBlank { "聊天" }, fontWeight = FontWeight.Medium) },
                                supportingContent = { Text(previewOf(result.content), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                overlineContent = { Text((result.senderName.ifBlank { "消息" }) + " · " + formatTime(com.glassous.brandy.data.model.Times.parse(result.createdAt))) },
                                leadingContent = { AppAvatar(result.chatAvatar, result.chatName, 42.dp) },
                                modifier = Modifier.clickable {
                                    val kind = if (result.isGroup) "group" else "friend"
                                    vm.prepare(kind, result.chatId, result.chatName, result.chatAvatar) { onOpenChat(kind, result.chatId) }
                                },
                            )
                        }
                    }
                    if (vm.users.isNotEmpty()) {
                        item { Section("用户") }
                        items(vm.users, key = { "user-" + it.id }) { user ->
                            ListItem(
                                headlineContent = { Text(user.displayName) },
                                supportingContent = { Text(if (user.id in friendIds) "@" + user.username else "@" + user.username + " · 还不是好友") },
                                leadingContent = { AppAvatar(user.avatar, user.displayName, 42.dp) },
                                modifier = if (user.id in friendIds) Modifier.clickable { onOpenFriend(user.id) } else Modifier,
                            )
                        }
                    }
                    if (messages.isEmpty() && vm.users.isEmpty() && local.isEmpty()) item { EmptyView("没有找到相关内容", "换一个关键词试试") }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ConversationResult(conv: ConversationEntity, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(conv.title) },
        supportingContent = { Text(previewOf(conv.lastPreview), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { AppAvatar(conv.avatar, conv.title, 42.dp) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
