package com.glassous.brandy.feature.chat

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.glassous.brandy.AppContainer
import com.glassous.brandy.CosUpload
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.core.realtime.ConnectionState
import com.glassous.brandy.data.local.MessageEntity
import com.glassous.brandy.data.local.MessageStatus
import com.glassous.brandy.data.model.GameDto
import com.glassous.brandy.data.model.GroupDto
import com.glassous.brandy.data.model.StickerDto
import com.glassous.brandy.ui.MessageBody
import com.glassous.brandy.ui.MessageFile
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.DetailPage
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.SheetAction
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.formatMessageTime
import com.glassous.brandy.ui.parseMessage
import com.glassous.brandy.ui.previewOf
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.statusBarsPadding
import com.glassous.brandy.feature.contacts.FriendProfileContent
import com.glassous.brandy.feature.groups.GroupOverviewContent
import com.glassous.glescompose.glass.SheetGlassSurface
import com.glassous.glescompose.layout.LocalBottomContentInset
import com.glassous.glescompose.navigation.LocalSharedTransitionScope
import com.glassous.glescompose.panel.ChatPanelOverlay
import com.glassous.glescompose.panel.ChatProfileHeader
import com.glassous.glescompose.panel.chatPanelBackdrop
import com.glassous.glescompose.panel.rememberChatPanelMotion
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.FloatingSheetSectionPosition
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.glescompose.topbar.GlassTopBarIconButton
import com.glassous.glescompose.topbar.PageBackdropBox
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.random.Random

private class ChatViewModel(
    private val container: AppContainer,
    val kind: String,
    val targetId: String,
) : ViewModel() {
    private val account = container.session.accountId
    val conversationId = container.chat.conversationId(kind, targetId)
    val conversation = container.chat.observeConversation(account, conversationId)
    private val limit = MutableStateFlow(80)
    val messages = limit.flatMapLatest { container.chat.observeMessages(account, conversationId, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var draft by mutableStateOf("")
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    var uploading by mutableStateOf(false)
        private set
    var groupTitle by mutableStateOf<String?>(null)
        private set
    var groupMembers by mutableStateOf(0)
        private set
    var stickers by mutableStateOf<List<StickerDto>?>(null)
        private set
    var stickerUploading by mutableStateOf(false)
        private set
    var stickerNotice by mutableStateOf("")
        private set

    private var draftLoaded = false
    private var loadingMore = false

    init {
        container.chat.setActive(conversationId)
        viewModelScope.launch {
            val conv = container.chat.observeConversation(account, conversationId).filterNotNull().first()
            if (!draftLoaded) { draft = conv.draft; draftLoaded = true }
        }
        if (kind == "group") {
            refreshGroupInfo()
            viewModelScope.launch {
                container.chat.groupEvents.collect { event ->
                    if (event?.first == targetId) refreshGroupInfo()
                }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(15_000)
                if (container.realtime.state.value != ConnectionState.Connected && container.chat.foreground.value) {
                    try { container.chat.refreshMessages(account, kind, targetId) } catch (_: ApiException) {}
                }
            }
        }
    }

    fun sync() {
        viewModelScope.launch {
            try {
                container.chat.refreshMessages(account, kind, targetId)
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载消息失败" }
        }
    }

    private fun refreshGroupInfo() {
        viewModelScope.launch {
            try {
                val group: GroupDto = container.service.group(targetId)
                groupTitle = group.title
                groupMembers = group.members.size
                container.chat.updateConversationInfo(account, kind, targetId, group.title, group.avatar)
            } catch (_: ApiException) {}
        }
    }

    fun updateDraft(value: String) {
        draft = value
        viewModelScope.launch { container.chat.setDraft(account, conversationId, value) }
    }

    fun send(quote: MessageEntity?) {
        val text = draft.trim()
        if (text.isEmpty()) return
        draft = ""
        viewModelScope.launch {
            container.chat.setDraft(account, conversationId, "")
            val ok = container.chat.sendMessage(
                account, conversationId, kind, targetId, text,
                quote?.serverId.orEmpty(), quote?.senderName.orEmpty(), quote?.let { previewOf(it.content, it.recalled) }.orEmpty(),
            )
            if (!ok) { error = "连接不可用，消息未发送，点击失败消息可重试"; notice = "" } else { error = null; notice = "" }
        }
    }

    fun upload(context: Context, uri: Uri) {
        if (uploading) return
        viewModelScope.launch {
            uploading = true
            notice = "正在上传…"
            error = null
            try {
                val uploaded = CosUpload.upload(context, uri, container.api, "root", chat = true)
                val fileType = when {
                    uploaded.mime.startsWith("image/") -> "image"
                    uploaded.mime.startsWith("video/") -> "video"
                    uploaded.mime.startsWith("audio/") -> "audio"
                    else -> "file"
                }
                val content = JSONObject().put("type", "chat_file").put("file_name", uploaded.name)
                    .put("file_size", uploaded.size).put("file_type", fileType).put("url", uploaded.url).put("cos_key", uploaded.key).toString()
                val ok = container.chat.sendMessage(account, conversationId, kind, targetId, content)
                notice = if (ok) "文件已发送" else ""
                if (!ok) error = "文件已上传，但连接不可用，点击失败消息可重试"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = ""; error = e.message ?: "上传失败" }
            finally { uploading = false }
        }
    }

    fun retry(item: MessageEntity) {
        viewModelScope.launch {
            val ok = container.chat.retryMessage(item, kind, targetId)
            if (!ok) error = "连接不可用，重试失败" else { error = null; notice = "" }
        }
    }

    fun loadStickers() {
        viewModelScope.launch {
            try {
                stickers = container.service.stickers()
                stickerNotice = ""
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { stickerNotice = e.message ?: "加载表情包失败" }
        }
    }

    fun sendSticker(url: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            val content = JSONObject().put("type", "sticker").put("url", url).toString()
            val ok = container.chat.sendMessage(account, conversationId, kind, targetId, content)
            if (!ok) { error = "连接不可用，表情未发送，点击失败消息可重试"; notice = "" } else { error = null; notice = "" }
        }
    }

    fun uploadSticker(context: Context, uri: Uri) {
        if (stickerUploading) return
        viewModelScope.launch {
            stickerUploading = true
            stickerNotice = "正在上传表情…"
            try {
                val uploaded = CosUpload.upload(context, uri, container.api, "root", chat = true)
                val ext = uploaded.name.substringAfterLast('.', "").lowercase()
                val looksImage = uploaded.mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")
                if (!looksImage) {
                    stickerNotice = "只能添加图片作为表情"
                } else {
                    container.service.addSticker(uploaded.url)
                    stickers = container.service.stickers()
                    stickerNotice = "已添加到表情包"
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { stickerNotice = e.message ?: "上传表情失败" }
            finally { stickerUploading = false }
        }
    }

    fun deleteSticker(id: String) {
        viewModelScope.launch {
            try {
                container.service.deleteSticker(id)
                stickers = container.service.stickers()
                stickerNotice = "已删除表情"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { stickerNotice = e.message ?: "删除表情失败" }
        }
    }

    fun recall(item: MessageEntity) {
        val serverId = item.serverId ?: return
        viewModelScope.launch {
            try { container.chat.recall(account, serverId); error = null }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "撤回失败" }
        }
    }

    fun edit(item: MessageEntity, content: String) {
        val serverId = item.serverId ?: return
        if (content.isBlank()) return
        viewModelScope.launch {
            try { container.chat.edit(account, serverId, content); error = null }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "编辑失败" }
        }
    }

    fun loadMore() {
        if (loadingMore) return
        loadingMore = true
        viewModelScope.launch {
            try {
                if (messages.value.size < container.chat.messageCount(account, conversationId)) {
                    limit.value += 40
                    delay(100)
                }
            } finally { loadingMore = false }
        }
    }

    override fun onCleared() {
        if (container.chat.activeConversation.value == conversationId) container.chat.setActive(null)
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun ChatScreen(
    container: AppContainer,
    kind: String,
    targetId: String,
    onBack: () -> Unit,
    onOpenInfo: () -> Unit,
    onNavigateGroupEdit: () -> Unit = onOpenInfo,
    onNavigateGroupAnnouncement: () -> Unit = onOpenInfo,
    onNavigateGroupMembers: () -> Unit = onOpenInfo,
    onNavigateGroupInvite: () -> Unit = onOpenInfo,
    onNavigateGroupAi: () -> Unit = onOpenInfo,
    onNavigateGroupLogs: () -> Unit = onOpenInfo,
    onExitGroup: () -> Unit = onBack,
    onFriendDeleted: () -> Unit = onBack,
) {
    val vm = appViewModel(key = "$kind-$targetId") { ChatViewModel(it, kind, targetId) }
    val conversation by vm.conversation.collectAsStateWithLifecycle(initialValue = null)
    val messages by vm.messages.collectAsStateWithLifecycle()
    val connection by container.realtime.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val screenScope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val account = container.session.accountId
    var quote by remember { mutableStateOf<MessageEntity?>(null) }
    var actionMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var editing by remember { mutableStateOf<MessageEntity?>(null) }
    var editText by remember { mutableStateOf("") }
    var showNew by remember { mutableStateOf(false) }
    var showStickers by remember { mutableStateOf(false) }
    var stickerDeleteTarget by remember { mutableStateOf<StickerDto?>(null) }
    var gameDialogId by remember { mutableStateOf<String?>(null) }
    var initialScrolled by remember { mutableStateOf(false) }
    val orderedMessages = remember(messages) { messages.asReversed() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.upload(context, uri)
    }
    val stickerPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.uploadSticker(context, uri)
    }
    DisposableEffect(vm.conversationId) {
        container.chat.setActive(vm.conversationId)
        onDispose { if (container.chat.activeConversation.value == vm.conversationId) container.chat.setActive(null) }
    }
    LaunchedEffect(vm.conversationId) {
        try { container.chat.markRead(account, vm.conversationId) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) {}
        if (container.chat.foreground.value) vm.sync()
    }

    LaunchedEffect(showStickers) {
        if (showStickers) vm.loadStickers()
    }
    LaunchedEffect(orderedMessages.lastOrNull()?.localId) {
        if (orderedMessages.isEmpty()) return@LaunchedEffect
        val total = listState.layoutInfo.totalItemsCount
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        val wasNearBottom = total == 0 || lastVisible >= total - 3
        if (!initialScrolled) {
            listState.scrollToItem(orderedMessages.lastIndex)
            initialScrolled = true
            showNew = false
        } else if (wasNearBottom) {
            listState.animateScrollToItem(orderedMessages.lastIndex)
            showNew = false
        } else {
            showNew = true
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { first ->
            if (initialScrolled && first <= 2 && messages.isNotEmpty()) vm.loadMore()
        }
    }

    val baseTitle = vm.groupTitle ?: conversation?.title?.takeIf { it.isNotBlank() } ?: if (kind == "group") "群聊" else "聊天"
    val displayTitle = if (kind == "group" && vm.groupMembers > 0) "$baseTitle (${vm.groupMembers})" else baseTitle
    val avatarUrl = conversation?.avatar.orEmpty()
    val connNotice = when (connection) {
        ConnectionState.Reconnecting -> "正在重连…"
        ConnectionState.Connecting -> "连接中…"
        ConnectionState.Disconnected -> "未连接"
        else -> ""
    }
    var panelOpen by remember { mutableStateOf(false) }
    val motion = rememberChatPanelMotion(open = panelOpen, onDismiss = { panelOpen = false })
    val sharedScope = LocalSharedTransitionScope.current
    val avatarSlot: @Composable (Modifier) -> Unit = { mod ->
        AppAvatar(url = avatarUrl, name = baseTitle, size = 96.dp, modifier = mod)
    }
    val bottomInset = LocalBottomContentInset.current

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(
            Modifier
                .fillMaxSize()
                .chatPanelBackdrop(motion),
        ) {
            PageBackdropBox(
                modifier = Modifier.fillMaxSize(),
                topBar = {
                    // 顶栏完全透明、无羽化，移除右侧三点菜单按钮，仅保留液态玻璃返回键与聊天面板入口
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        GlassTopBarIconButton(
                            onClick = onBack,
                            size = 44.dp,
                            modifier = Modifier.align(Alignment.TopStart),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (sharedScope != null) {
                            ChatProfileHeader(
                                motion = motion,
                                sharedTransitionScope = sharedScope,
                                title = displayTitle,
                                onOpen = { panelOpen = true },
                                modifier = Modifier.align(Alignment.TopCenter),
                                avatar = avatarSlot,
                            )
                        }
                    }
                },
            ) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val topInset = com.glassous.glescompose.layout.LocalTopContentInset.current
                        if (messages.isEmpty()) {
                            Column(
                                Modifier.fillMaxSize().padding(top = topInset + 108.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (vm.error == null) Text("开始聊天吧", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 12.dp,
                                    end = 12.dp,
                                    top = topInset + 108.dp,
                                    bottom = 10.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (connNotice.isNotBlank()) {
                                    item(key = "__conn_notice__") { InlineNotice(connNotice) }
                                }
                                vm.error?.let { err ->
                                    item(key = "__err_notice__") { InlineNotice(err, isError = true, onRetry = vm::sync) }
                                }
                                itemsIndexed(orderedMessages, key = { _, item -> item.localId }) { index, item ->
                                    val previous = orderedMessages.getOrNull(index - 1)
                                    val showTime = previous == null || item.createdAt - previous.createdAt > 5 * 60_000L
                                    Column(Modifier.fillMaxWidth()) {
                                        if (showTime && item.createdAt > 0) {
                                            Text(
                                                formatMessageTime(item.createdAt),
                                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            )
                                        }
                                        MessageItem(
                                            item = item, own = item.senderId == account, kind = kind, showSender = kind == "group",
                                            onLongClick = { actionMessage = item },
                                            onOpenUrl = { url -> if (url.startsWith("http")) runCatching { uriHandler.openUri(url) } },
                                            onOpenGame = { id -> if (id.isNotBlank()) gameDialogId = id },
                                            onRetry = { vm.retry(item) },
                                        )
                                    }
                                }
                            }
                        }
                        if (messages.isEmpty() && (connNotice.isNotBlank() || vm.error != null)) {
                            Column(Modifier.fillMaxWidth().padding(top = topInset + 108.dp)) {
                                if (connNotice.isNotBlank()) InlineNotice(connNotice)
                                vm.error?.let { InlineNotice(it, isError = true, onRetry = vm::sync, modifier = Modifier.padding(top = 4.dp)) }
                            }
                        }
                        if (showNew) {
                            Surface(
                                onClick = { showNew = false; screenScope.launch { listState.animateScrollToItem(orderedMessages.lastIndex.coerceAtLeast(0)) } },
                                shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                            ) { Text("有新消息", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge) }
                        }
                    }
                    ChatInputBar(vm, quote, onClearQuote = { quote = null }, onPickFile = { picker.launch(arrayOf("*/*")) }, onOpenStickers = { showStickers = true })
                }
            }
        }
        if (sharedScope != null) {
            motion.transition.AnimatedVisibility(
                visible = { it },
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                modifier = Modifier.fillMaxSize(),
            ) {
                ChatPanelOverlay(
                    motion = motion,
                    sharedTransitionScope = sharedScope,
                    title = displayTitle,
                    avatar = avatarSlot,
                    onDismiss = { panelOpen = false },
                    edgeFeatherEnabled = false,
                ) {
                    if (kind == "group") {
                        GroupOverviewContent(
                            container = container,
                            groupId = targetId,
                            modifier = Modifier.fillMaxSize().padding(bottom = bottomInset),
                            onEdit = { panelOpen = false; onNavigateGroupEdit() },
                            onAnnouncement = { panelOpen = false; onNavigateGroupAnnouncement() },
                            onMembers = { panelOpen = false; onNavigateGroupMembers() },
                            onInvite = { panelOpen = false; onNavigateGroupInvite() },
                            onAi = { panelOpen = false; onNavigateGroupAi() },
                            onLogs = { panelOpen = false; onNavigateGroupLogs() },
                            onExit = { panelOpen = false; onExitGroup() },
                        )
                    } else {
                        FriendProfileContent(
                            container = container,
                            userId = targetId,
                            modifier = Modifier.fillMaxSize().padding(bottom = bottomInset),
                            showHeader = false,
                            showMessageButton = false,
                            onDeleted = { panelOpen = false; onFriendDeleted() },
                        )
                    }
                }
            }
        }
    }

    actionMessage?.let { message ->
        val sheetState = rememberFloatingBottomSheetState()
        FloatingBottomSheet(onDismissRequest = { actionMessage = null }, sheetState = sheetState) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                SheetGlassSurface(
                    shape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Full),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        if (!message.recalled) {
                            SheetAction(Icons.Default.ContentCopy, "复制") {
                                clipboard.setText(AnnotatedString(parseMessage(message.content).text.ifBlank { message.content }))
                                actionMessage = null
                            }
                            SheetAction(Icons.Default.Reply, "引用") {
                                quote = message
                                actionMessage = null
                            }
                        }
                        if (message.senderId == account && message.serverId != null && !message.recalled) {
                            SheetAction(Icons.Outlined.DeleteOutline, "撤回", danger = true) { actionMessage = null; vm.recall(message) }
                            if (parseMessage(message.content).kind == "text") {
                                SheetAction(Icons.Default.Edit, "编辑") {
                                    actionMessage = null
                                    editText = message.content
                                    editing = message
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (editing != null) {
        val target = editing!!
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("编辑消息") },
            text = { FormTextField(editText, { editText = it }, "消息内容", singleLine = false, minLines = 2) },
            confirmButton = { TextButton(onClick = { vm.edit(target, editText.trim()); editing = null }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("取消") } },
        )
    }
    if (showStickers) {
        val sheetState = rememberFloatingBottomSheetState()
        FloatingBottomSheet(onDismissRequest = { showStickers = false }, sheetState = sheetState) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                SheetGlassSurface(
                    shape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Full),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("表情包", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (vm.stickerUploading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    IconButton(onClick = { stickerPicker.launch(arrayOf("image/*")) }, enabled = !vm.stickerUploading) { Icon(Icons.Default.Add, "添加表情") }
                }
                if (vm.stickerNotice.isNotBlank()) {
                    Text(vm.stickerNotice, Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if ((vm.stickers?.isNotEmpty() == true)) {
                    Text("点击发送 · 长按删除", Modifier.padding(horizontal = 20.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
                when (val list = vm.stickers) {
                    null -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else -> if (list.isEmpty()) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("还没有自定义表情", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                            FilledTonalButton(onClick = { stickerPicker.launch(arrayOf("image/*")) }, enabled = !vm.stickerUploading) { Text("添加表情") }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            gridItems(list, key = { it.id }) { sticker ->
                                Box(
                                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .combinedClickable(
                                            onClick = { showStickers = false; vm.sendSticker(sticker.url) },
                                            onLongClick = { stickerDeleteTarget = sticker },
                                        ),
                                ) {
                                    AsyncImage(
                                        model = sticker.url, contentDescription = "表情", contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
                }
            }
        }
    }
    stickerDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { stickerDeleteTarget = null },
            title = { Text("删除表情") },
            text = { Text("确定要从表情包中删除这个表情吗？") },
            confirmButton = { TextButton(onClick = { stickerDeleteTarget = null; vm.deleteSticker(target.id) }) { Text("删除", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { stickerDeleteTarget = null }) { Text("取消") } },
        )
    }
    gameDialogId?.let { id -> GameRoomDialog(container, id, account) { gameDialogId = null } }
}

@Composable
private fun ChatInputBar(vm: ChatViewModel, quote: MessageEntity?, onClearQuote: () -> Unit, onPickFile: () -> Unit, onOpenStickers: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 8.dp, vertical = 8.dp)) {
            if (vm.notice.isNotBlank()) Text(vm.notice, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (quote != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.weight(1f)) {
                        Column(Modifier.padding(8.dp)) {
                            Text("引用 " + quote.senderName.ifBlank { "消息" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(previewOf(quote.content, quote.recalled), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    IconButton(onClick = onClearQuote) { Icon(Icons.Default.Close, "取消引用") }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                IconButton(onClick = onOpenStickers) { Icon(Icons.Outlined.EmojiEmotions, "表情包") }
                IconButton(onClick = onPickFile, enabled = !vm.uploading) {
                    if (vm.uploading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.AttachFile, "发送文件")
                }
                TextField(
                    value = vm.draft, onValueChange = vm::updateDraft, modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 140.dp),
                    placeholder = { Text("发消息…") }, maxLines = 5,
                    shape = RoundedCornerShape(24.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = { vm.send(quote); onClearQuote() },
                    enabled = vm.draft.isNotBlank(),
                    modifier = Modifier.padding(bottom = 2.dp).size(44.dp).background(
                        if (vm.draft.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape,
                    ),
                ) { Icon(Icons.AutoMirrored.Filled.Send, "发送", tint = if (vm.draft.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageItem(
    item: MessageEntity, own: Boolean, kind: String, showSender: Boolean,
    onLongClick: () -> Unit, onOpenUrl: (String) -> Unit, onOpenGame: (String) -> Unit, onRetry: () -> Unit,
) {
    if (item.recalled) {
        Text(
            "${if (own) "你" else if (kind == "group") item.senderName.ifBlank { "成员" } else "对方"}撤回了一条消息",
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        return
    }
    val body = parseMessage(item.content)
    val isSticker = body.kind == "sticker"
    Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.align(if (own) Alignment.CenterEnd else Alignment.CenterStart).widthIn(max = if (isSticker) 220.dp else 300.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (!own && kind == "group") {
                AppAvatar(item.senderAvatar, item.senderName.ifBlank { "成员" }, 34.dp)
                Spacer(Modifier.width(8.dp))
            }
            Column(horizontalAlignment = if (own) Alignment.End else Alignment.Start) {
                if (!own && kind == "group" && showSender) {
                    Text(item.senderName.ifBlank { "成员" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                }
                if (isSticker) {
                    Column(modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onLongClick)) {
                        if (item.quoteContent.isNotBlank()) QuoteBlock(item)
                        if (body.url.isNotBlank()) {
                            AsyncImage(
                                model = body.url, contentDescription = "表情", contentScale = ContentScale.Fit,
                                modifier = Modifier.size(120.dp),
                            )
                        } else {
                            FileCard(Icons.Outlined.Image, "表情", "图片地址无效")
                        }
                    }
                } else {
                    Surface(
                        shape = if (own) RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp),
                        color = if (own) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.combinedClickable(onClick = { if (body.url.isNotBlank()) onOpenUrl(body.url) }, onLongClick = onLongClick),
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            if (item.quoteContent.isNotBlank()) QuoteBlock(item)
                            when (body.kind) {
                                "image" -> {
                                    if (body.url.isNotBlank()) {
                                        AsyncImage(
                                            model = body.url, contentDescription = body.title, contentScale = ContentScale.Crop,
                                            modifier = Modifier.width(220.dp).heightIn(min = 120.dp, max = 280.dp).clip(RoundedCornerShape(12.dp)),
                                        )
                                        if (body.uploading) Text("正在发送 ${body.progress}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                                    } else {
                                        FileCard(Icons.Outlined.Image, body.title.ifBlank { "图片" }, formatFileSize(body.fileSize))
                                    }
                                }
                                "video" -> FileCard(Icons.Outlined.PlayCircleOutline, body.title.ifBlank { "视频" }, formatFileSize(body.fileSize))
                                "audio" -> FileCard(Icons.Outlined.PlayCircleOutline, body.title.ifBlank { "语音" }, formatFileSize(body.fileSize))
                                "file" -> FileCard(Icons.Outlined.Description, body.title.ifBlank { "文件" }, formatFileSize(body.fileSize))
                                "share" -> FileCard(
                                    if (body.isFolder) Icons.Outlined.Folder else Icons.Outlined.Description,
                                    body.title.ifBlank { if (body.isFolder) "文件夹" else "文件分享" },
                                    listOf(if (body.isFolder) "文件夹" else "文件", formatFileSize(body.fileSize)).filter { it.isNotBlank() }.joinToString(" · "),
                                )
                                "bundle" -> BundleCard(body, onOpenUrl)
                                "game" -> GameCard(body, own, onOpenGame)
                                "unsupported" -> Text("暂不支持的消息类型", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else -> Text(body.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                if (item.edited) Text("已编辑", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                if (own && item.status != MessageStatus.SENT) {
                    Text(
                        when (item.status) {
                            MessageStatus.PENDING -> "发送中…"
                            MessageStatus.UNCERTAIN -> "连接中断，待确认"
                            else -> "发送失败 · 点击重试"
                        },
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.clickable(enabled = item.status == MessageStatus.FAILED, onClick = onRetry).padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuoteBlock(item: MessageEntity) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Text(
            (item.quoteSenderName.ifBlank { "引用" } + "：" + previewOf(item.quoteContent)), maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FileCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Row(Modifier.widthIn(min = 160.dp, max = 240.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun bundleFileIcon(file: MessageFile) = when (file.fileType) {
    "image" -> Icons.Outlined.Image
    "video", "audio" -> Icons.Outlined.PlayCircleOutline
    else -> Icons.Outlined.Description
}

@Composable
private fun BundleCard(body: MessageBody, onOpenUrl: (String) -> Unit) {
    Column(Modifier.widthIn(min = 200.dp, max = 276.dp)) {
        if (body.bundleText.isNotBlank()) {
            Text(body.bundleText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(bottom = 6.dp))
        }
        body.files.take(4).forEach { file ->
            Row(
                Modifier.fillMaxWidth().then(if (file.url.startsWith("http")) Modifier.clickable { onOpenUrl(file.url) } else Modifier).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(bundleFileIcon(file), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(file.name.ifBlank { "文件" }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = if (file.uploading) "上传中 ${file.progress}%" else formatFileSize(file.size)
                    if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (body.files.size > 4) {
            Text("还有 ${body.files.size - 4} 个文件", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        if (body.files.isEmpty() && body.fileCount > 0) {
            FileCard(Icons.Outlined.Description, "文件合集", "${body.fileCount} 个文件")
        }
    }
}

@Composable
private fun GameCard(body: MessageBody, own: Boolean, onOpenGame: (String) -> Unit) {
    val statusText = when (body.gameStatus) {
        "pending" -> "等待加入"
        "active" -> "进行中"
        "finished" -> "已结束"
        else -> body.gameStatus.ifBlank { "未知" }
    }
    val (containerColor, contentColor) = when (body.gameStatus) {
        "pending" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "active" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(Modifier.widthIn(min = 210.dp, max = 276.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (body.gameType == "dice") "🎲 " else "✊✌️✋ ") + body.title,
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Surface(shape = RoundedCornerShape(999.dp), color = containerColor) {
                Text(statusText, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = contentColor)
            }
        }
        Spacer(Modifier.height(6.dp))
        val description = when (body.gameStatus) {
            "pending" -> if (own) "你发起了对战邀请，等待对手加入…" else "${body.creatorName.ifBlank { "对方" }} 发起了对战邀请，快来加入吧！"
            "active" -> "对战正在火热进行中…"
            "finished" -> when {
                body.winnerName == "平局" -> "比赛结束，双方握手言和（平局）！"
                body.winnerName.isNotBlank() -> "比赛结束，获胜者是：${body.winnerName}"
                else -> "比赛已结束"
            }
            else -> "点击查看对战详情"
        }
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (body.gameId.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(onClick = { onOpenGame(body.gameId) }, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 6.dp)) {
                Text(if (body.gameStatus == "pending" && !own) "加入对战" else "查看详情")
            }
        }
    }
}

@Composable
private fun RowScope.PlayerColumn(player: com.glassous.brandy.data.model.GamePlayerDto?) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        if (player != null) {
            AppAvatar(player.avatar, player.nickname.ifBlank { "玩家" }, 44.dp)
            Text(player.nickname.ifBlank { "玩家" }, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Text("${player.score} 分", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        } else {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) { Text("?", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text("等待加入", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun GameRoomDialog(container: AppContainer, gameId: String, account: String, onDismiss: () -> Unit) {
    var game by remember(gameId) { mutableStateOf<GameDto?>(null) }
    var error by remember(gameId) { mutableStateOf<String?>(null) }
    var loading by remember(gameId) { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(gameId) {
        loading = true
        try {
            game = container.service.game(gameId)
            error = null
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "加载游戏失败" }
        finally { loading = false }
    }
    val join: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                try { game = container.service.joinGame(gameId); error = null }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "加入失败" }
                finally { busy = false }
            }
        }
    }
    val submitMove: (Any) -> Unit = { value ->
        if (!busy) {
            busy = true
            scope.launch {
                try { game = container.service.makeMove(gameId, value); error = null }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "出招失败" }
                finally { busy = false }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (game?.type) { "rps" -> "猜拳对战室"; "dice" -> "骰子点数室"; else -> "游戏" }) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                error?.let { InlineNotice(it, isError = true) }
                val current = game
                when {
                    loading && current == null -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    current == null -> if (error == null) Text("游戏房间不存在", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            PlayerColumn(current.players.getOrNull(0))
                            Text("VS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            PlayerColumn(current.players.getOrNull(1))
                        }
                        Spacer(Modifier.height(14.dp))
                        val me = current.players.firstOrNull { it.userId == account }
                        when (current.status) {
                            "pending" -> {
                                Text("游戏正在等待挑战者加入。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (me == null && current.players.size < 2) {
                                    Spacer(Modifier.height(12.dp))
                                    Button(onClick = join, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "加入中…" else "加入对战") }
                                } else if (me != null) {
                                    Text("等待另一位玩家加入后开始对战…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                            "active" -> {
                                Text("第 ${current.currentRound} / ${current.maxRounds} 轮", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(8.dp))
                                val round = current.rounds.firstOrNull { it.roundNum == current.currentRound }
                                val hasMoved = round?.moves?.containsKey(account) == true
                                if (me == null) {
                                    Text("正在观战，等待玩家出招…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else if (hasMoved) {
                                    Text("你已出招，等待对手行动…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else if (current.type == "rps") {
                                    Text("请选择：", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilledTonalButton(onClick = { submitMove("rock") }, enabled = !busy, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)) { Text("✊ 石头") }
                                        FilledTonalButton(onClick = { submitMove("scissors") }, enabled = !busy, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)) { Text("✌️ 剪刀") }
                                        FilledTonalButton(onClick = { submitMove("paper") }, enabled = !busy, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)) { Text("✋ 布") }
                                    }
                                } else {
                                    Button(onClick = { submitMove(Random.nextInt(1, 7)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "摇骰子中…" else "🎲 摇骰子") }
                                }
                            }
                            "finished" -> {
                                val result = when {
                                    current.winnerName == "平局" -> "比赛结束，双方握手言和（平局）！"
                                    current.winnerName.isNotBlank() -> "比赛结束，获胜者：${current.winnerName}"
                                    else -> "比赛已结束"
                                }
                                Text(result, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                            }
                            else -> Text("未知状态", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
