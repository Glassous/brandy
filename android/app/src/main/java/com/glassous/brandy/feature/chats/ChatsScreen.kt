package com.glassous.brandy.feature.chats

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.glassous.brandy.ui.components.BrandyPageTopBar
import com.glassous.brandy.ui.components.ChatAnchor
import com.glassous.brandy.ui.components.ConnectionIndicator
import com.glassous.brandy.ui.components.LocalChatOverlay
import com.glassous.brandy.ui.components.chatPress
import com.glassous.glescompose.glass.LiquidGlassActionMenuDefaults
import com.glassous.glescompose.glass.LiquidGlassActionMenuItem
import com.glassous.glescompose.glass.LiquidGlassActionMenuOverlay
import com.glassous.glescompose.glass.LiquidGlassActionMenuState
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.navigation.LocalSecondaryActiveOriginsState
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.material3.CircularProgressIndicator
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import com.glassous.brandy.navigation.BrandyOrigins
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.EmptyView
import com.glassous.brandy.ui.components.ErrorView
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.LoadingView
import com.glassous.brandy.ui.components.SheetAction
import com.glassous.brandy.ui.formatTime
import com.glassous.brandy.ui.icons.AnimatedActionPlusIcon
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.brandy.ui.previewOf
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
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

    private val requests = Semaphore(4)
    private val profiles = android.util.LruCache<String, Pair<Long, QuickProfile>>(64)

    // Visible rows load before a tap. Off-screen work is cancelled by produceState.
    suspend fun preload(item: ConversationEntity): QuickProfile {
        val cached = profiles.get(item.id)
        if (cached != null && android.os.SystemClock.elapsedRealtime() - cached.first < 60_000) return cached.second
        val result = try {
            requests.withPermit {
                withTimeoutOrNull(4_000) {
                    if (item.kind == "group") QuickProfile(group = container.service.group(item.targetId))
                    else QuickProfile(friend = container.service.userById(item.targetId))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (result != null) profiles.put(item.id, android.os.SystemClock.elapsedRealtime() to result)
        return result ?: cached?.second ?: QuickProfile()
    }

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
    menuState: LiquidGlassActionMenuState,
    active: Boolean,
    onOpenChat: (ConversationEntity) -> Unit,
    onOpenContacts: () -> Unit,
    onOpenSearch: () -> Unit,
    onNewGroup: () -> Unit,
    onAddFriend: () -> Unit,
    onQrScan: () -> Unit,
) {
    val vm = appViewModel { ChatsViewModel(it) }
    val list by vm.conversations.collectAsStateWithLifecycle(initialValue = null)
    val connection by vm.connection.collectAsStateWithLifecycle()
    val overlay = LocalChatOverlay.current
    var pending by remember { mutableStateOf<String?>(null) }
    BackHandler(pending != null) { pending = null }
    LaunchedEffect(active, menuState.expanded, overlay.visible) {
        if (!active || menuState.expanded || overlay.visible) pending = null
    }
    var deleting by remember { mutableStateOf<ConversationEntity?>(null) }
    val backdrop = rememberLayerBackdrop()
    val topPadding = pageTopBarTopPadding(extra = 4.dp)
    Box(Modifier.fillMaxSize()) {
        PageBackdropBox(
            contentBackdrop = backdrop,
            modifier = Modifier.fillMaxSize(),
            topBar = {
                BrandyPageTopBar(title = "聊天")
                ConnectionIndicator(connection, LocalTopContentInset.current + 10.dp)
            },
        ) {
            Column(Modifier.fillMaxSize()) {
                val refreshError = vm.error
                val data = list
                when {
                    data == null && refreshError == null -> LoadingView(Modifier.padding(top = topPadding))
                    data == null && refreshError != null -> ErrorView(refreshError, vm::refresh, Modifier.padding(top = topPadding))
                    data.orEmpty().isEmpty() && refreshError != null && !vm.refreshing -> ErrorView(refreshError, vm::refresh, Modifier.padding(top = topPadding))
                    data.orEmpty().isEmpty() -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding + 24.dp)) {
                        item { EmptyView("还没有会话", "从联系人中找一位朋友，或者新建一个群聊", "去联系人", onOpenContacts) }
                    }
                    else -> {
                        val rows = data.orEmpty()
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding + 24.dp),
                        ) {
                            if (refreshError != null) item {
                                InlineNotice("刷新失败：$refreshError", isError = true, onRetry = vm::refresh)
                            }
                            items(rows, key = { it.id }) { item ->
                                val profile by produceState<QuickProfile?>(null, vm, item.id, item.avatar, item.title, connection == ConnectionState.Connected) {
                                    value = vm.preload(item)
                                }
                                val requested = pending == item.id
                                LaunchedEffect(profile, requested, active) {
                                    val ready = profile ?: return@LaunchedEffect
                                    if (!active || pending != item.id || overlay.visible || menuState.expanded) return@LaunchedEffect
                                    pending = null
                                    overlay.show(avatar = item.id) {
                                        val live = list?.firstOrNull { it.id == item.id } ?: item
                                        ProfileQuickCard(
                                            ready, item.copy(muted = live.muted, pinnedAt = live.pinnedAt),
                                            onPin = { vm.togglePin(item.id) },
                                            onMute = { vm.toggleMute(item.id) },
                                            onChat = { overlay.dismiss(); onOpenChat(live) },
                                        )
                                    }
                                }
                                androidx.compose.runtime.DisposableEffect(item.id) {
                                    onDispose { if (pending == item.id) pending = null }
                                }
                                ConversationRow(
                                    item = item,
                                    loading = requested && profile == null,
                                    onClick = { pending = null; onOpenChat(item) },
                                    onAvatar = { pending = item.id },
                                    onLongClick = { anchor ->
                                        overlay.show(anchor) {
                                            val live = list?.firstOrNull { it.id == item.id } ?: item
                                            SheetAction(BrandyIcons.Pin, if (live.pinnedAt > 0) "取消置顶" else "置顶会话") {
                                                overlay.dismiss()
                                                vm.togglePin(item.id)
                                            }
                                            SheetAction(BrandyIcons.BellOff, if (live.muted) "关闭免打扰" else "消息免打扰") {
                                                overlay.dismiss()
                                                vm.toggleMute(item.id)
                                            }
                                            SheetAction(BrandyIcons.Trash, "删除本地记录", danger = true) {
                                                overlay.dismiss()
                                                deleting = item
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        LiquidGlassActionMenuOverlay(
            items = listOf(
                LiquidGlassActionMenuItem.Action("发起群聊", icon = BrandyIcons.GroupAdd, onClick = onNewGroup),
                LiquidGlassActionMenuItem.Action("添加朋友", icon = BrandyIcons.UserAdd, onClick = onAddFriend),
                LiquidGlassActionMenuItem.Action("扫码", icon = BrandyIcons.Scan, onClick = onQrScan),
            ),
            backdrop = backdrop,
            state = menuState,
            topPadding = LocalTopContentInset.current + 6.dp,
            endPadding = 16.dp,
            capsuleSize = DpSize(88.dp, 44.dp),
            menuEndInset = LiquidGlassActionMenuDefaults.MenuHorizontalInset + 12.dp,
        ) { state ->
            SharedCardOriginContainer(origin = BrandyOrigins.Search, shape = CircleShape) {
                IconButton(onClick = onOpenSearch, modifier = Modifier.size(44.dp)) {
                    Icon(BrandyIcons.Search, "搜索", Modifier.size(20.dp))
                }
            }
            IconButton(onClick = state::expand, interactionSource = state.triggerInteractionSource, modifier = Modifier.size(44.dp)) {
                AnimatedActionPlusIcon(
                    expanded = state.expanded,
                    contentDescription = "发起聊天",
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
    deleting?.let { target ->
        LiquidGlassAlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除本地记录") },
            text = { Text("仅删除本机上的聊天记录，服务器上的消息仍然保留；再次打开会话会重新获取历史。") },
            confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.deleteLocal(target.id); deleting = null }) { Text("删除", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { deleting = null }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ConversationRow(
    item: ConversationEntity, loading: Boolean, onClick: () -> Unit,
    onAvatar: () -> Unit, onLongClick: (ChatAnchor) -> Unit,
) {
    val overlay = LocalChatOverlay.current
    val origin = BrandyOrigins.chat(item.id)
    val opened = origin in LocalSecondaryActiveOriginsState.current.value
    Box(Modifier.fillMaxWidth().chatPress(onClick, onLongClick)) {
        SharedCardOriginContainer(origin, RoundedCornerShape(16.dp)) { titleModifier ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(66.dp).height(52.dp))
                ConversationSummary(item, titleModifier)
            }
        }
        Box(Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(52.dp)) {
            androidx.compose.animation.AnimatedVisibility(
                visible = !opened && overlay.avatarId != item.id, enter = EnterTransition.None, exit = ExitTransition.None,
            ) {
                BadgedBox(badge = {
                    if (item.unread > 0 && !item.muted) {
                        Badge { Text(if (item.unread > 99) "99+" else item.unread.toString()) }
                    }
                }) {
                    AppAvatar(item.avatar, item.title, 52.dp,
                        conversationAvatar(item.id).clip(CircleShape).clickable(onClick = onAvatar))
                }
            }
            if (loading) CircularProgressIndicator(Modifier.fillMaxSize(), strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ConversationSummary(item: ConversationEntity, titleModifier: Modifier) {
    Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.title, modifier = Modifier.weight(1f).then(titleModifier), style = MaterialTheme.typography.titleMedium,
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
            if (item.muted) Icon(BrandyIcons.BellOff, "免打扰", modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.outline)
        }
    }
}
