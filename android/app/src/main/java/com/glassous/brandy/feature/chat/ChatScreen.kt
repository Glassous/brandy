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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Reply
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.glassous.brandy.data.model.GroupDto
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    container: AppContainer,
    kind: String,
    targetId: String,
    onBack: () -> Unit,
    onOpenInfo: () -> Unit,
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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.upload(context, uri)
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

    LaunchedEffect(messages.firstOrNull()?.localId) {
        if (messages.isNotEmpty()) {
            if (listState.firstVisibleItemIndex <= 1) {
                listState.animateScrollToItem(0)
                showNew = false
            } else {
                showNew = true
            }
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (last >= messages.size - 4 && messages.isNotEmpty()) vm.loadMore()
        }
    }

    val title = vm.groupTitle ?: conversation?.title?.takeIf { it.isNotBlank() } ?: if (kind == "group") "群聊" else "聊天"
    val subtitle = when {
        kind == "group" && vm.groupMembers > 0 -> "${vm.groupMembers} 人"
        connection == ConnectionState.Reconnecting -> "正在重连…"
        connection == ConnectionState.Connecting -> "连接中…"
        connection == ConnectionState.Disconnected -> "未连接"
        else -> ""
    }

    DetailPage(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        actions = { IconButton(onClick = onOpenInfo) { Icon(Icons.Default.MoreVert, "聊天信息") } },
        bottomBar = { ChatInputBar(vm, quote, onClearQuote = { quote = null }, onPickFile = { picker.launch(arrayOf("*/*")) }) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                vm.error?.let { InlineNotice(it, isError = true, onRetry = vm::sync, modifier = Modifier.padding(top = 4.dp)) }
                if (messages.isEmpty()) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (vm.error == null) Text("开始聊天吧", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        state = listState, reverseLayout = true, modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(messages, key = { _, item -> item.localId }) { index, item ->
                            val older = messages.getOrNull(index + 1)
                            val showTime = older == null || item.createdAt - older.createdAt > 5 * 60_000L
                            MessageItem(
                                item = item, own = item.senderId == account, kind = kind, showTime = showTime, showSender = kind == "group",
                                onLongClick = { actionMessage = item },
                                onOpenUrl = { url -> if (url.startsWith("http")) runCatching { uriHandler.openUri(url) } },
                                onRetry = { vm.retry(item) },
                            )
                        }
                    }
                }
            }
            if (showNew) {
                Surface(
                    onClick = { showNew = false; screenScope.launch { listState.animateScrollToItem(0) } },
                    shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                ) { Text("有新消息", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge) }
            }
        }
    }

    actionMessage?.let { message ->
        ModalBottomSheet(onDismissRequest = { actionMessage = null }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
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
}

@Composable
private fun ChatInputBar(vm: ChatViewModel, quote: MessageEntity?, onClearQuote: () -> Unit, onPickFile: () -> Unit) {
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
    item: MessageEntity, own: Boolean, kind: String, showTime: Boolean, showSender: Boolean,
    onLongClick: () -> Unit, onOpenUrl: (String) -> Unit, onRetry: () -> Unit,
) {
    if (showTime) {
        Text(
            formatMessageTime(item.createdAt), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
    if (item.recalled) {
        Text(
            "${if (own) "你" else if (kind == "group") item.senderName.ifBlank { "成员" } else "对方"}撤回了一条消息",
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        return
    }
    val body = parseMessage(item.content)
    Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.align(if (own) Alignment.CenterEnd else Alignment.CenterStart).widthIn(max = 300.dp),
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
                Surface(
                    shape = if (own) RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp),
                    color = if (own) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.combinedClickable(onClick = { if (body.url.isNotBlank()) onOpenUrl(body.url) }, onLongClick = onLongClick),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        if (item.quoteContent.isNotBlank()) {
                            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                                Text(
                                    (item.quoteSenderName.ifBlank { "引用" } + "：" + item.quoteContent), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        when (body.kind) {
                            "image" -> {
                                AsyncImage(
                                    model = body.url, contentDescription = body.title, contentScale = ContentScale.Crop,
                                    modifier = Modifier.width(220.dp).heightIn(min = 120.dp, max = 280.dp).clip(RoundedCornerShape(12.dp)),
                                )
                            }
                            "video" -> FileCard(Icons.Outlined.PlayCircleOutline, body.title.ifBlank { "视频" }, formatFileSize(body.fileSize))
                            "audio" -> FileCard(Icons.Outlined.PlayCircleOutline, body.title.ifBlank { "语音" }, formatFileSize(body.fileSize))
                            "file" -> FileCard(Icons.Outlined.Description, body.title.ifBlank { "文件" }, formatFileSize(body.fileSize))
                            "share" -> FileCard(Icons.Outlined.Description, body.title.ifBlank { "文件分享" }, "文件分享 · " + formatFileSize(body.fileSize))
                            "bundle" -> FileCard(Icons.Outlined.Description, "文件合集", if (body.fileCount > 0) "${body.fileCount} 个文件" else "")
                            else -> Text(item.content, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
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
