package com.glassous.brandy.feature.drive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.CosUpload
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.data.model.FriendDto
import com.glassous.brandy.navigation.BrandyOrigins
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.ConfirmDialog
import com.glassous.brandy.ui.components.DetailPage
import com.glassous.brandy.ui.components.EmptyView
import com.glassous.brandy.ui.components.ErrorView
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.LoadingView
import com.glassous.brandy.ui.components.SheetAction
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.formatTime
import com.glassous.glescompose.glass.SheetGlassSurface
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.FloatingSheetSectionPosition
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private class DriveViewModel(private val container: AppContainer, private val folderId: String?) : ViewModel() {
    private val account = container.session.accountId
    private val parentId = folderId ?: "root"
    private val cacheKey = "drive-items-$parentId"
    var items by mutableStateOf<List<DiskItemDto>?>(null)
        private set
    var folderName by mutableStateOf("")
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    var uploading by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var friends by mutableStateOf<List<FriendDto>?>(null)
        private set

    init {
        viewModelScope.launch {
            val cached = runCatching {
                container.cache.get(account, cacheKey, object : TypeToken<List<DiskItemDto>>() {})?.filter { it.id.isNotBlank() }?.distinctBy { it.id }
            }.getOrNull()
            if (cached != null) items = cached
            if (folderId != null) {
                folderName = runCatching {
                    container.cache.get(account, "drive-folder-$folderId", object : TypeToken<String>() {})
                }.getOrNull().orEmpty()
            }
        }
    }

    fun loadFriends() {
        viewModelScope.launch {
            try { friends = container.service.friends() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {}
        }
    }

    fun refresh() {
        viewModelScope.launch {
            try {
                val list = container.service.diskItems(folderId).filter { it.id.isNotBlank() }.distinctBy { it.id }
                items = list
                error = null
                container.cache.put(account, cacheKey, container.api.gson.toJson(list))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "加载云盘失败" }
        }
    }

    fun rememberFolder(item: DiskItemDto, onDone: () -> Unit) {
        folderName = item.name
        viewModelScope.launch {
            container.cache.put(account, "drive-folder-${item.id}", container.api.gson.toJson(item.name))
            onDone()
        }
    }

    fun rememberItem(item: DiskItemDto, onDone: () -> Unit) {
        viewModelScope.launch {
            container.cache.put(account, "drive-item-${item.id}", container.api.gson.toJson(item))
            onDone()
        }
    }

    fun upload(context: Context, uri: Uri) {
        if (uploading) return
        viewModelScope.launch {
            uploading = true
            notice = "正在上传…"
            error = null
            try {
                CosUpload.upload(context, uri, container.api, parentId)
                notice = "上传完成"
                refresh()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = ""; error = e.message ?: "上传失败" }
            finally { uploading = false }
        }
    }

    fun createFolder(name: String) = mutate("文件夹已创建") { container.service.createFolder(name, folderId) }
    fun rename(item: DiskItemDto, name: String) = mutate("已重命名") { container.service.renameItem(item.id, name) }
    fun delete(item: DiskItemDto) = mutate("已移到回收站") { container.service.deleteItem(item.id) }

    fun createShare(item: DiskItemDto) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                val share = container.service.createShare(item.id)
                copyLink(share.code)
                notice = "分享链接已复制"
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "分享失败" }
            finally { busy = false }
        }
    }

    fun shareToFriend(item: DiskItemDto, friend: FriendDto) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                container.service.shareToFriend(item.id, friend.id)
                notice = "已发送给 ${friend.displayName}"
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "发送失败" }
            finally { busy = false }
        }
    }

    private fun copyLink(code: String) {
        val manager = container.appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("分享链接", "https://brandy.glassous.top/s/$code"))
    }

    private fun mutate(message: String, block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                block()
                notice = message
                error = null
                refresh()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "操作失败" }
            finally { busy = false }
        }
    }
}

@Composable
private fun itemIcon(item: DiskItemDto) = when {
    item.type == "folder" -> Icons.Outlined.Folder
    item.name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "gif", "webp", "heic") -> Icons.Outlined.Image
    item.name.substringAfterLast('.', "").lowercase() in setOf("mp4", "mov", "mkv", "webm", "avi") -> Icons.Outlined.Movie
    else -> Icons.Outlined.Description
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveListScreen(
    container: AppContainer, folderId: String?, bottomPadding: Dp, onBack: (() -> Unit)?,
    onOpenFolder: (String) -> Unit, onOpenFile: (String) -> Unit,
    onTrash: () -> Unit, onShares: () -> Unit, onOffline: () -> Unit, onTransfer: () -> Unit,
    onPicker: (String, String) -> Unit,
) {
    val vm = appViewModel(key = "drive-${folderId ?: "root"}") { DriveViewModel(it, folderId) }
    val currentItems = vm.items
    val currentFolderName = vm.folderName
    val context = androidx.compose.ui.platform.LocalContext.current
    var showFabSheet by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(false) }
    var folderNameInput by remember { mutableStateOf("") }
    var actionItem by remember { mutableStateOf<DiskItemDto?>(null) }
    var renaming by remember { mutableStateOf<DiskItemDto?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<DiskItemDto?>(null) }
    var friendTarget by remember { mutableStateOf<DiskItemDto?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.upload(context, uri)
    }
    LaunchedEffect(Unit) { vm.refresh(); vm.loadFriends() }

    val topPadding = pageTopBarTopPadding(extra = 4.dp)
    PageBackdropBox(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        topBar = {
            FixedPageTopBar(
                title = if (onBack == null) "云盘" else currentFolderName.ifBlank { "文件夹" },
                onBack = onBack,
                edgeFeatherEnabled = false,
            )
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(top = topPadding)) {
                if (onBack == null) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onTrash) { Text("回收站") }
                        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onShares) { Text("我的分享") }
                        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onOffline) { Text("离线下载") }
                        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onTransfer) { Text("转存分享") }
                    }
                }
                if (vm.uploading) InlineNotice("正在上传文件…")
                if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
                vm.error?.takeIf { currentItems != null }?.let { InlineNotice(it, isError = true, onRetry = vm::refresh) }
                when {
                    currentItems == null && vm.error != null -> ErrorView(vm.error ?: "", vm::refresh)
                    currentItems == null -> LoadingView()
                    currentItems.isEmpty() -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = (if (onBack == null) bottomPadding else 0.dp) + 92.dp)) {
                        item { EmptyView("这里还是空的", "上传文件或新建文件夹开始整理内容", "上传文件", { picker.launch(arrayOf("*/*")) }) }
                    }
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = (if (onBack == null) bottomPadding else 0.dp) + 92.dp)) {
                        items(currentItems, key = { it.id }) { item ->
                            SharedCardOriginContainer(origin = BrandyOrigins.driveItem(item.id), shape = RoundedCornerShape(16.dp)) { titleModifier ->
                                ListItem(
                                    content = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = titleModifier) },
                                    supportingContent = {
                                        Text(if (item.type == "folder") "文件夹 · " + formatTime(com.glassous.brandy.data.model.Times.parse(item.updatedAt.ifBlank { item.createdAt })) else listOf(formatFileSize(item.size), formatTime(com.glassous.brandy.data.model.Times.parse(item.updatedAt.ifBlank { item.createdAt }))).filter { it.isNotBlank() }.joinToString(" · "))
                                    },
                                    leadingContent = { Icon(itemIcon(item), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp)) },
                                    trailingContent = { IconButton(shapes = IconButtonDefaults.shapes(), onClick = { actionItem = item }) { Icon(Icons.Default.MoreVert, "更多操作") } },
                                    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                                    onClick = {
                                        if (item.type == "folder") vm.rememberFolder(item) { onOpenFolder(item.id) }
                                        else vm.rememberItem(item) { onOpenFile(item.id) }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            MediumFloatingActionButton(
                onClick = { showFabSheet = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = (if (onBack == null) bottomPadding else 0.dp) + 16.dp),
            ) { Icon(Icons.Default.Add, "上传或新建") }
        }
    }

    if (showFabSheet) {
        val sheetState = rememberFloatingBottomSheetState()
        FloatingBottomSheet(onDismissRequest = { showFabSheet = false }, sheetState = sheetState) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = handleTopInset, bottom = 16.dp),
            ) {
                SheetGlassSurface(
                    shape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Full),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        SheetAction(Icons.Outlined.Description, if (vm.uploading) "上传中…" else "上传文件") { showFabSheet = false; if (!vm.uploading) picker.launch(arrayOf("*/*")) }
                        SheetAction(Icons.Outlined.Folder, "新建文件夹") { showFabSheet = false; folderNameInput = ""; newFolder = true }
                        if (onBack != null) {
                            SheetAction(Icons.Outlined.DeleteOutline, "回收站") { showFabSheet = false; onTrash() }
                            SheetAction(Icons.AutoMirrored.Outlined.Send, "我的分享") { showFabSheet = false; onShares() }
                            SheetAction(Icons.AutoMirrored.Outlined.DriveFileMove, "离线下载") { showFabSheet = false; onOffline() }
                            SheetAction(Icons.Outlined.ContentCopy, "转存分享") { showFabSheet = false; onTransfer() }
                        }
                    }
                }
            }
        }
    }
    if (newFolder) AlertDialog(
        onDismissRequest = { newFolder = false }, title = { Text("新建文件夹") },
        text = { FormTextField(folderNameInput, { folderNameInput = it }, "文件夹名称") },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { newFolder = false; vm.createFolder(folderNameInput.trim()) }, enabled = folderNameInput.isNotBlank()) { Text("创建") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { newFolder = false }) { Text("取消") } },
    )
    actionItem?.let { item ->
        val sheetState = rememberFloatingBottomSheetState()
        FloatingBottomSheet(onDismissRequest = { actionItem = null }, sheetState = sheetState) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = handleTopInset, bottom = 16.dp),
            ) {
                SheetGlassSurface(
                    shape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Full),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        SheetAction(Icons.Outlined.DriveFileRenameOutline, "重命名") { actionItem = null; renameInput = item.name; renaming = item }
                        SheetAction(Icons.AutoMirrored.Outlined.DriveFileMove, "移动到…") { actionItem = null; onPicker("move", item.id) }
                        SheetAction(Icons.Outlined.FolderCopy, "复制到…") { actionItem = null; onPicker("copy", item.id) }
                        SheetAction(Icons.Outlined.ContentCopy, "复制分享链接") { actionItem = null; vm.createShare(item) }
                        SheetAction(Icons.AutoMirrored.Outlined.Send, "发送给好友") { actionItem = null; friendTarget = item }
                        SheetAction(Icons.Outlined.DeleteOutline, "移到回收站", danger = true) { actionItem = null; deleting = item }
                    }
                }
            }
        }
    }
    renaming?.let { item -> AlertDialog(
        onDismissRequest = { renaming = null }, title = { Text("重命名") },
        text = { FormTextField(renameInput, { renameInput = it }, "新名称") },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { val name = renameInput.trim(); renaming = null; if (name.isNotBlank()) vm.rename(item, name) }) { Text("保存") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { renaming = null }) { Text("取消") } },
    ) }
    deleting?.let { item -> ConfirmDialog("移到回收站", "“${item.name}”将被移到回收站，之后可以恢复。", "移到回收站", { deleting = null; vm.delete(item) }, { deleting = null }, danger = true) }
    friendTarget?.let { item -> FriendPickerSheet(item.name, vm.friends.orEmpty(), vm::shareToFriend, item) { friendTarget = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FriendPickerSheet(title: String, friends: List<FriendDto>, onPick: (DiskItemDto, FriendDto) -> Unit, item: DiskItemDto, onDismiss: () -> Unit) {
    val sheetState = rememberFloatingBottomSheetState()
    FloatingBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = handleTopInset)) {
            SheetGlassSurface(
                shape = sheetMetrics.concentricCardShape(FloatingSheetSectionPosition.Full),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Text("发送“$title”给", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                    if (friends.isEmpty()) Text("没有可用好友", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else LazyColumn(Modifier.fillMaxWidth().height(320.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                        items(friends, key = { it.id }) { friend ->
                            ListItem(
                                content = { Text(friend.displayName) },
                                leadingContent = { AppAvatar(friend.avatar, friend.displayName, 42.dp) },
                                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                                onClick = { onPick(item, friend); onDismiss() },
                            )
                        }
                    }
                }
            }
        }
    }
}

private class FileDetailViewModel(private val container: AppContainer, private val itemId: String) : ViewModel() {
    private val account = container.session.accountId
    var item by mutableStateOf<DiskItemDto?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var friends by mutableStateOf<List<FriendDto>?>(null)
        private set
    private val cacheKey = "drive-item-$itemId"

    init {
        viewModelScope.launch {
            item = container.cache.get(account, cacheKey, object : TypeToken<DiskItemDto>() {})
            if (item == null) error = "文件信息已失效，请返回云盘重新打开"
        }
        viewModelScope.launch { try { friends = container.service.friends() } catch (_: ApiException) {} }
    }

    private fun mutate(message: String, block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                block(); notice = message; error = null
                item?.let { container.cache.put(account, cacheKey, container.api.gson.toJson(it)) }
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "操作失败" }
            finally { busy = false }
        }
    }
    fun rename(name: String) {
        val current = item ?: return
        mutate("已重命名") { container.service.renameItem(current.id, name); item = current.copy(name = name) }
    }
    fun share() {
        val current = item ?: return
        viewModelScope.launch {
            try {
                val share = container.service.createShare(current.id)
                val manager = container.appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                manager.setPrimaryClip(ClipData.newPlainText("分享链接", "https://brandy.glassous.top/s/${share.code}"))
                notice = "分享链接已复制"
                error = null
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "分享失败" }
        }
    }
    fun shareToFriend(friend: FriendDto) {
        val current = item ?: return
        mutate("已发送给 ${friend.displayName}") { container.service.shareToFriend(current.id, friend.id) }
    }
    fun delete(onDone: () -> Unit) {
        val current = item ?: return
        mutate("已移到回收站") { container.service.deleteItem(current.id); onDone() }
    }
    fun open(context: Context) {
        val current = item ?: return
        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(current.url))) }
            .onSuccess { notice = "已交给系统打开" }
            .onFailure { error = "没有可打开此文件的应用" }
    }
    fun download(context: Context) {
        val current = item ?: return
        if (!current.url.startsWith("http")) { error = "文件地址不可用"; return }
        runCatching {
            val filename = current.name.replace(Regex("[\\\\/\\u0000-\\u001F]"), "_")
            val request = android.app.DownloadManager.Request(Uri.parse(current.url)).setTitle(filename)
                .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, filename)
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager).enqueue(request)
        }.onSuccess { notice = "已加入系统下载" }.onFailure { error = "下载失败" }
    }
}

@Composable
fun DriveFileScreen(
    container: AppContainer, itemId: String, onBack: () -> Unit,
    onPicker: (String, String) -> Unit, onDeleted: () -> Unit,
) {
    val vm = appViewModel(key = "drive-file-$itemId") { FileDetailViewModel(it, itemId) }
    val item = vm.item
    val context = androidx.compose.ui.platform.LocalContext.current
    var renaming by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    var choosingFriend by remember { mutableStateOf(false) }
    DetailPage(title = item?.name ?: "文件详情", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            vm.error?.let { InlineNotice(it, isError = true) }
            if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
            if (item == null) {
                if (vm.error == null) LoadingView(Modifier.height(240.dp))
            } else {
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(58.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(itemIcon(item), null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(30.dp)) }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOf(formatFileSize(item.size), formatTime(com.glassous.brandy.data.model.Times.parse(item.updatedAt.ifBlank { item.createdAt }))).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column {
                        if (item.type != "folder") {
                            SheetAction(Icons.Outlined.Description, "打开文件") { vm.open(context) }
                            SheetAction(Icons.AutoMirrored.Outlined.DriveFileMove, "下载到设备") { vm.download(context) }
                        }
                        SheetAction(Icons.Outlined.DriveFileRenameOutline, "重命名") { renameInput = item.name; renaming = true }
                        SheetAction(Icons.Outlined.ContentCopy, "复制分享链接") { vm.share() }
                        SheetAction(Icons.AutoMirrored.Outlined.Send, "发送给好友") { choosingFriend = true }
                        SheetAction(Icons.AutoMirrored.Outlined.DriveFileMove, "移动到…") { onPicker("move", item.id) }
                        SheetAction(Icons.Outlined.FolderCopy, "复制到…") { onPicker("copy", item.id) }
                        SheetAction(Icons.Outlined.DeleteOutline, "移到回收站", danger = true) { deleting = true }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (renaming) AlertDialog(
        onDismissRequest = { renaming = false }, title = { Text("重命名") },
        text = { FormTextField(renameInput, { renameInput = it }, "新名称") },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { renaming = false; vm.rename(renameInput.trim()) }, enabled = renameInput.isNotBlank()) { Text("保存") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { renaming = false }) { Text("取消") } },
    )
    if (deleting) ConfirmDialog("移到回收站", "删除后可在回收站中恢复。", "移到回收站", { deleting = false; vm.delete(onDeleted) }, { deleting = false }, danger = true)
    if (choosingFriend) item?.let { current ->
        FriendPickerSheet(current.name, vm.friends.orEmpty(), { _, friend -> vm.shareToFriend(friend) }, current) { choosingFriend = false }
    }
}

@Composable
fun DrivePickerScreen(container: AppContainer, operation: String, itemId: String, onBack: () -> Unit) {
    val account = container.session.accountId
    var path by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var folders by remember { mutableStateOf<List<DiskItemDto>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(path) {
        try {
            error = null
            folders = container.service.diskItems(path.lastOrNull()?.first).filter { it.type == "folder" && it.id != itemId }
        } catch (e: ApiException) { error = e.message ?: "加载文件夹失败" }
    }
    val title = if (operation == "move") "移动到" else "复制到"
    val goUp = { if (path.isEmpty()) onBack() else path = path.dropLast(1) }
    DetailPage(title = title, onBack = goUp) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            error?.let { InlineNotice(it, isError = true) }
            Text("目标：" + (if (path.isEmpty()) "云盘根目录" else path.joinToString(" / ") { it.second }), Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            val list = folders
            when {
                list == null && error == null -> LoadingView()
                list != null && list.isEmpty() -> EmptyView("没有子文件夹", "可以直接选择当前目录")
                else -> LazyColumn(Modifier.weight(1f)) {
                    items(list.orEmpty(), key = { it.id }) { folder ->
                        ListItem(
                            content = { Text(folder.name) },
                            leadingContent = { Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.primary) },
                            onClick = { path = path + (folder.id to folder.name) },
                        )
                    }
                }
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(), onClick = {
                        if (busy) return@FilledTonalButton
                        busy = true
                        scope.launch {
                            try {
                                val target = path.lastOrNull()?.first ?: "root"
                                if (operation == "move") container.service.moveItems(listOf(itemId), target) else container.service.copyItems(listOf(itemId), target)
                                onBack()
                            } catch (e: ApiException) { error = e.message ?: "操作失败" } finally { busy = false }
                        }
                    },
                    enabled = !busy, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                ) { Text(if (operation == "move") "移动到这里" else "复制到这里") }
            }
        }
    }
}
