package com.glassous.brandy.feature.drive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.CosUpload
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.data.model.DiskUsageDto
import com.glassous.brandy.data.model.FolderCrumbDto
import com.glassous.brandy.data.model.FriendDto
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.AppAvatar
import com.glassous.brandy.ui.components.BrandyPageTopBar
import com.glassous.brandy.ui.components.ConfirmDialog
import com.glassous.brandy.ui.components.DetailPage
import com.glassous.brandy.ui.components.EmptyView
import com.glassous.brandy.ui.components.FloatingPrimaryActionButton
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.LoadingView
import com.glassous.brandy.ui.components.SheetAction
import com.glassous.brandy.ui.components.TopBarActionButton
import com.glassous.brandy.ui.components.TopBarActionCapsule
import com.glassous.brandy.ui.components.preview.UnifiedPreviewStage
import com.glassous.brandy.ui.components.previewType
import com.glassous.brandy.ui.icons.AnimatedActionPlusIcon
import com.glassous.brandy.ui.icons.AnimatedSearchCloseIcon
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.glass.LiquidGlassActionMenuDefaults
import com.glassous.glescompose.glass.LiquidGlassActionMenuItem
import com.glassous.glescompose.glass.LiquidGlassActionMenuOverlay
import com.glassous.glescompose.glass.rememberLiquidGlassActionMenuState
import com.glassous.glescompose.layout.LocalTopContentInset
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.glescompose.topbar.FixedPageTopBar
import com.glassous.glescompose.topbar.PageBackdropBox
import com.glassous.glescompose.topbar.TopEdgeFeather
import com.glassous.glescompose.topbar.pageTopBarTopPadding
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private class DriveViewModel(private val container: AppContainer, private val folderId: String?) : ViewModel() {
    private val account = container.session.accountId
    private val parentId = folderId ?: "root"
    private val cacheKey = "drive-items-$parentId"
    private var listRefresh: Job? = null
    var items by mutableStateOf<List<DiskItemDto>?>(null)
        private set
    var usage by mutableStateOf<DiskUsageDto?>(null)
        private set
    var crumbs by mutableStateOf<List<FolderCrumbDto>>(emptyList())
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
            val cached = withContext(Dispatchers.IO) {
                runCatching {
                    container.cache.get(account, cacheKey, object : TypeToken<List<DiskItemDto>>() {})
                        ?.filter { it.id.isNotBlank() }?.distinctBy { it.id }
                }.getOrNull()
            }
            if (items == null && cached != null) items = cached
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
        listRefresh?.cancel()
        listRefresh = viewModelScope.launch {
            try {
                val list = withContext(Dispatchers.IO) {
                    container.service.diskItems(folderId).filter { it.id.isNotBlank() }.distinctBy { it.id }
                }
                items = list
                error = null
                withContext(Dispatchers.IO) {
                    container.cache.put(account, cacheKey, container.api.gson.toJson(list))
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "加载云盘失败" }
        }
        viewModelScope.launch {
            if (folderId == null) {
                runCatching { withContext(Dispatchers.IO) { container.service.diskUsage() } }.onSuccess { usage = it }
            } else {
                runCatching { withContext(Dispatchers.IO) { container.service.folderPath(folderId) } }.onSuccess { crumbs = it }
            }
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
    fun batchDelete(ids: List<String>, onDone: () -> Unit) {
        if (ids.isEmpty() || busy) return
        viewModelScope.launch {
            busy = true
            try {
                container.service.batchDeleteItems(ids)
                notice = "已将 ${ids.size} 项移到回收站"
                error = null
                onDone()
                refresh()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "批量删除失败" }
            finally { busy = false }
        }
    }

    fun createShare(item: DiskItemDto, password: String = "", expireDays: Int = 0) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                val share = container.service.createShare(item.id, password.trim(), expireDays)
                val suffix = if (password.isNotBlank()) "（提取码：${password.trim()}）" else ""
                copyLink(share.code)
                notice = "分享链接已复制$suffix"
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveListScreen(
    container: AppContainer, folder: DiskItemDto?, bottomPadding: Dp, onBack: (() -> Unit)?,
    active: Boolean,
    onOpenFolder: (DiskItemDto) -> Unit, onOpenFile: (DiskItemDto) -> Unit,
    onTrash: () -> Unit, onShares: () -> Unit, onOffline: () -> Unit, onTransfer: () -> Unit,
    onPicker: (String, String) -> Unit,
) {
    val folderId = folder?.id
    val vm = appViewModel(key = "drive-${folderId ?: "root"}") { DriveViewModel(it, folderId) }
    val currentItems = vm.items
    val currentFolderName = vm.crumbs.lastOrNull()?.name ?: folder?.name.orEmpty()
    val context = androidx.compose.ui.platform.LocalContext.current
    val menuState = rememberLiquidGlassActionMenuState()
    val backdrop = rememberLayerBackdrop()
    var newFolder by remember { mutableStateOf(false) }
    var folderNameInput by remember { mutableStateOf("") }
    var actionItem by remember { mutableStateOf<DiskItemDto?>(null) }
    var renaming by remember { mutableStateOf<DiskItemDto?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<DiskItemDto?>(null) }
    var shareTarget by remember { mutableStateOf<DiskItemDto?>(null) }
    var sharePassword by remember { mutableStateOf("") }
    var shareExpireDays by remember { mutableStateOf(0) }
    var friendTarget by remember { mutableStateOf<DiskItemDto?>(null) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    val multiSelect = selectedIds.isNotEmpty()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.upload(context, uri)
    }
    var searching by rememberSaveable { mutableStateOf(false) }
    var extrasHidden by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val searchFieldState = remember { TextFieldState(query) }
    val focusManager = LocalFocusManager.current
    val searchFocusRequester = remember { FocusRequester() }
    fun enterSearch() {
        if (menuState.expanded) menuState.dismiss()
        searching = true
        extrasHidden = true
    }
    fun clearSearch() {
        if (selectedIds.isNotEmpty()) selectedIds = emptySet()
        searchFieldState.clearText()
        query = ""
        extrasHidden = false
    }
    fun closeSearch() {
        searching = false
        extrasHidden = false
        searchFieldState.clearText()
        query = ""
        focusManager.clearFocus()
    }
    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }.collect { next ->
            if (query != next) {
                selectedIds = emptySet()
                query = next
                if (searching) extrasHidden = next.isNotEmpty()
            }
        }
    }
    LaunchedEffect(active) {
        if (active) vm.refresh()
        else if (menuState.expanded) menuState.dismiss()
    }
    LaunchedEffect(multiSelect) {
        if (multiSelect && menuState.expanded) menuState.dismiss()
    }
    LaunchedEffect(searching) {
        if (searching) {
            try {
                searchFocusRequester.requestFocus()
            } catch (_: IllegalStateException) {
                // Ignore if text field is not yet attached on the first frame.
            }
        }
    }
    LaunchedEffect(Unit) { vm.loadFriends() }
    BackHandler(enabled = active && (multiSelect || searching)) {
        if (multiSelect) selectedIds = emptySet() else closeSearch()
    }

    val topPadding = pageTopBarTopPadding(extra = 4.dp)
    val menuItems = buildList {
        add(
            LiquidGlassActionMenuItem.Action(
                label = if (vm.uploading) "上传中…" else "上传文件",
                icon = BrandyIcons.Upload,
                onClick = { if (!vm.uploading) picker.launch(arrayOf("*/*")) },
            ),
        )
        add(
            LiquidGlassActionMenuItem.Action(
                label = "新建文件夹",
                icon = BrandyIcons.FolderAdd,
                onClick = { folderNameInput = ""; newFolder = true },
            ),
        )
        if (onBack != null) {
            add(LiquidGlassActionMenuItem.Action("回收站", icon = BrandyIcons.Trash, onClick = onTrash))
            add(LiquidGlassActionMenuItem.Action("我的分享", icon = BrandyIcons.Share, onClick = onShares))
            add(LiquidGlassActionMenuItem.Action("离线下载", icon = BrandyIcons.CloudDownload, onClick = onOffline))
            add(LiquidGlassActionMenuItem.Action("转存分享", icon = BrandyIcons.FolderCopy, onClick = onTransfer))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val targetCapsuleWidth = if (searching && !multiSelect) {
            (maxWidth - 32.dp).coerceAtLeast(88.dp)
        } else {
            88.dp
        }
        val capsuleWidth by animateDpAsState(
            targetValue = targetCapsuleWidth,
            animationSpec = androidx.compose.animation.core.spring(
                dampingRatio = 0.84f,
                stiffness = 460f,
            ),
            label = "driveSearchCapsuleWidth",
        )
        PageBackdropBox(
            contentBackdrop = backdrop,
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            topBar = {
                TopEdgeFeather(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(LocalTopContentInset.current + 88.dp),
                )
                AnimatedVisibility(
                    visible = !searching || multiSelect,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                    enter = fadeIn(tween(180)) + slideInHorizontally(tween(200)) { -it / 8 },
                    exit = fadeOut(tween(130)) + slideOutHorizontally(tween(160)) { -it / 8 },
                ) {
                    Box(Modifier.fillMaxWidth()) {
                        FixedPageTopBar(
                            title = when {
                                multiSelect -> "已选 ${selectedIds.size} 项"
                                onBack == null -> "云盘"
                                else -> currentFolderName.ifBlank { "文件夹" }
                            },
                            onBack = if (multiSelect) { { selectedIds = emptySet() } } else onBack,
                            backgroundColor = Color.Transparent,
                            edgeFeatherEnabled = false,
                            backIcon = BrandyIcons.ArrowBack,
                        )
                    }
                }
            },
        ) {
            DriveBrowser(
                items = currentItems, query = query, selected = selectedIds, topPadding = topPadding, bottomPadding = bottomPadding,
                onOpen = { item ->
                    if (item.type == "folder") onOpenFolder(item)
                    else onOpenFile(item)
                },
                onSelect = { id -> selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id },
                onMore = { actionItem = it },
                onUpload = { if (!vm.uploading) picker.launch(arrayOf("*/*")) },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = !extrasHidden,
                        enter = fadeIn(tween(220)) + expandVertically(tween(240), expandFrom = Alignment.Top),
                        exit = fadeOut(tween(150)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top),
                    ) {
                        if (onBack == null) {
                            DriveOverview(vm.usage, onShares, onOffline, onTransfer, onTrash)
                        } else if (vm.crumbs.isNotEmpty()) {
                            Text(
                                "云盘 / " + vm.crumbs.joinToString(" / ") { it.name },
                                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (vm.uploading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
                    vm.error?.let { InlineNotice(it, isError = true, onRetry = vm::refresh) }
                    if (currentItems == null && vm.error == null) LoadingView(Modifier.height(200.dp))
                }
            }
        }

        LiquidGlassActionMenuOverlay(
            items = menuItems,
            backdrop = backdrop,
            state = menuState,
            topPadding = LocalTopContentInset.current + 6.dp,
            endPadding = 16.dp,
            capsuleSize = DpSize(capsuleWidth, 44.dp),
            menuEndInset = LiquidGlassActionMenuDefaults.MenuHorizontalInset + 12.dp,
        ) { state ->
            val mode = when {
                multiSelect -> "multi"
                searching -> "search"
                else -> "normal"
            }
            AnimatedContent(
                targetState = mode,
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },
                label = "driveCapsuleMode",
            ) { activeMode ->
                when (activeMode) {
                    "multi" -> Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { confirmBatchDelete = true }, modifier = Modifier.size(44.dp)) {
                            Icon(BrandyIcons.Trash, "批量删除", modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
                        }
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { selectedIds = emptySet() }, modifier = Modifier.size(44.dp)) {
                            Icon(BrandyIcons.Close, "取消选择", modifier = Modifier.size(20.dp))
                        }
                    }
                    "search" -> Row(
                        modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            BrandyIcons.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier.weight(1f).widthIn(min = 1.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                state = searchFieldState,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                onKeyboardAction = { focusManager.clearFocus() },
                                decorator = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (searchFieldState.text.isEmpty()) {
                                            Text(
                                                text = "搜索当前文件夹",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                                maxLines = 1,
                                            )
                                        }
                                        innerTextField()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester),
                            )
                        }
                        IconButton(
                            shapes = IconButtonDefaults.shapes(),
                            onClick = ::clearSearch,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                BrandyIcons.Backspace,
                                contentDescription = "清空搜索",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (query.isNotEmpty() || extrasHidden) 1f else 0.42f,
                                ),
                            )
                        }
                        IconButton(
                            shapes = IconButtonDefaults.shapes(),
                            onClick = ::closeSearch,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                BrandyIcons.Close,
                                contentDescription = "退出搜索",
                                modifier = Modifier.size(19.dp),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = ::enterSearch, modifier = Modifier.size(44.dp)) {
                            AnimatedSearchCloseIcon(searching = false, modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            shapes = IconButtonDefaults.shapes(),
                            onClick = state::expand,
                            interactionSource = state.triggerInteractionSource,
                            modifier = Modifier.size(44.dp),
                        ) {
                            AnimatedActionPlusIcon(
                                expanded = state.expanded,
                                contentDescription = "上传或新建",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    if (newFolder) LiquidGlassAlertDialog(
        onDismissRequest = { newFolder = false }, title = { Text("新建文件夹") },
        text = { FormTextField(folderNameInput, { folderNameInput = it }, "文件夹名称") },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { newFolder = false; vm.createFolder(folderNameInput.trim()) }, enabled = folderNameInput.isNotBlank()) { Text("创建") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { newFolder = false }) { Text("取消") } },
    )
    if (confirmBatchDelete) ConfirmDialog(
        "批量移到回收站",
        "选中的 ${selectedIds.size} 项将被移到回收站，之后可以恢复。",
        "删除",
        {
            val ids = selectedIds.toList()
            confirmBatchDelete = false
            vm.batchDelete(ids) { selectedIds = emptySet() }
        },
        { confirmBatchDelete = false },
        danger = true,
    )
    actionItem?.let { item ->
        val sheetState = rememberFloatingBottomSheetState()
        FloatingBottomSheet(onDismissRequest = { actionItem = null }, sheetState = sheetState) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = handleTopInset, bottom = 16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    SheetAction(BrandyIcons.Edit, "重命名") { actionItem = null; renameInput = item.name; renaming = item }
                    SheetAction(BrandyIcons.FolderMove, "移动到…") { actionItem = null; onPicker("move", item.id) }
                    SheetAction(BrandyIcons.FolderCopy, "复制到…") { actionItem = null; onPicker("copy", item.id) }
                    SheetAction(BrandyIcons.Copy, "复制分享链接") { actionItem = null; sharePassword = ""; shareExpireDays = 0; shareTarget = item }
                    SheetAction(BrandyIcons.Send, "发送给好友") { actionItem = null; friendTarget = item }
                    SheetAction(BrandyIcons.Trash, "移到回收站", danger = true) { actionItem = null; deleting = item }
                }
            }
        }
    }
    renaming?.let { item -> LiquidGlassAlertDialog(
        onDismissRequest = { renaming = null }, title = { Text("重命名") },
        text = { FormTextField(renameInput, { renameInput = it }, "新名称") },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { val name = renameInput.trim(); renaming = null; if (name.isNotBlank()) vm.rename(item, name) }) { Text("保存") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { renaming = null }) { Text("取消") } },
    ) }
    deleting?.let { item -> ConfirmDialog("移到回收站", "“${item.name}”将被移到回收站，之后可以恢复。", "移到回收站", { deleting = null; vm.delete(item) }, { deleting = null }, danger = true) }
    shareTarget?.let { item ->
        LiquidGlassAlertDialog(
            onDismissRequest = { shareTarget = null },
            title = { Text("创建分享链接") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FormTextField(sharePassword, { sharePassword = it }, "提取码（选填，留空则公开访问）")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "永久", 1 to "1天", 7 to "7天", 30 to "30天").forEach { (days, label) ->
                            com.glassous.brandy.ui.components.BrandyGlassPillChip(
                                label = label,
                                selected = shareExpireDays == days,
                                onClick = { shareExpireDays = days },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                    val pwd = sharePassword
                    val days = shareExpireDays
                    shareTarget = null
                    vm.createShare(item, pwd, days)
                }) { Text("创建并复制") }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { shareTarget = null }) { Text("取消") }
            },
        )
    }
    friendTarget?.let { item -> FriendPickerSheet(item.name, vm.friends.orEmpty(), vm::shareToFriend, item) { friendTarget = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FriendPickerSheet(title: String, friends: List<FriendDto>, onPick: (DiskItemDto, FriendDto) -> Unit, item: DiskItemDto, onDismiss: () -> Unit) {
    val sheetState = rememberFloatingBottomSheetState()
    FloatingBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = handleTopInset)) {
            Column(Modifier.fillMaxWidth()) {
                Text("发送“$title”给", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                if (friends.isEmpty()) Text("没有可用好友", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else LazyColumn(Modifier.fillMaxWidth().height(320.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                    items(friends, key = { it.id }) { friend ->
                        ListItem(
                            content = { Text(friend.displayName) },
                            leadingContent = { AppAvatar(friend.avatar, friend.displayName, 42.dp) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            onClick = { onPick(item, friend); onDismiss() },
                        )
                    }
                }
            }
        }
    }
}

private class FileDetailViewModel(private val container: AppContainer, initialItem: DiskItemDto) : ViewModel() {
    var item by mutableStateOf(initialItem)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var friends by mutableStateOf<List<FriendDto>?>(null)
        private set

    init {
        viewModelScope.launch { try { friends = container.service.friends() } catch (_: ApiException) {} }
    }

    private fun mutate(message: String, block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try {
                block(); notice = message; error = null
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "操作失败" }
            finally { busy = false }
        }
    }
    fun rename(name: String) {
        val current = item
        mutate("已重命名") { container.service.renameItem(current.id, name); item = current.copy(name = name) }
    }
    fun share() {
        val current = item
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
        val current = item
        mutate("已发送给 ${friend.displayName}") { container.service.shareToFriend(current.id, friend.id) }
    }
    fun delete(onDone: () -> Unit) {
        val current = item
        mutate("已移到回收站") { container.service.deleteItem(current.id); onDone() }
    }
    fun open(context: Context) {
        val current = item
        if (current.url.toHttpUrlOrNull() == null) { error = "文件地址不可用"; return }
        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(current.url))) }
            .onSuccess { notice = "已交给系统打开" }
            .onFailure { error = "没有可打开此文件的应用" }
    }
    fun download(context: Context) {
        val current = item
        if (current.url.toHttpUrlOrNull() == null) { error = "文件地址不可用"; return }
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
    container: AppContainer, initialItem: DiskItemDto, onBack: () -> Unit,
    onPicker: (String, String) -> Unit, onDeleted: () -> Unit,
) {
    val vm = appViewModel(key = "drive-file-${initialItem.id}") { FileDetailViewModel(it, initialItem) }
    val item = vm.item
    val context = androidx.compose.ui.platform.LocalContext.current
    val autoFloat by container.prefs.autoFloatOnBack.collectAsStateWithLifecycle()
    val (_, launchExternal) = com.glassous.brandy.ui.components.preview.rememberExternalOpenLauncher()
    var renaming by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    var choosingFriend by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    var showTopBar by remember { mutableStateOf(true) }
    val fileType = remember(item.name) { previewType(item.name) }
    val stageBg = if (fileType.isVisualMedia) Color.Black else MaterialTheme.colorScheme.background
    val previewSource = remember(item.url) { com.glassous.brandy.ui.components.preview.UnifiedPreviewSource.Remote(item.url, container.api.http) }

    LaunchedEffect(item.id) {
        container.previewSession.setFullScreenActive()
    }

    fun minimizeAndBack() {
        if (fileType.isMedia) {
            container.previewSession.minimize(
                com.glassous.brandy.feature.preview.floating.FloatingPreviewSession(
                    id = item.url.ifBlank { item.id },
                    name = item.name,
                    size = item.size,
                    type = fileType,
                    detail = driveMetadata(item),
                    restoreRoute = com.glassous.brandy.navigation.BrandyRoute.DriveFile(item),
                    subtitleHint = com.glassous.brandy.ui.components.preview.previewTypeLabel(fileType),
                ),
                startExpanded = fileType == com.glassous.brandy.ui.components.PreviewType.Video,
            )
        }
        onBack()
    }

    fun handleBack() {
        if (autoFloat && fileType.isMedia) {
            minimizeAndBack()
        } else {
            if (fileType.isMedia) container.media.stopAndClear()
            onBack()
        }
    }

    BackHandler(enabled = !showActions && !renaming && !deleting && !choosingFriend) {
        handleBack()
    }

    UnifiedPreviewStage(
        backgroundColor = stageBg,
        onBack = ::handleBack,
        showTopBar = showTopBar,
        capsuleActions = {
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = { launchExternal(previewSource, item.name, item.size, false) },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(BrandyIcons.OpenInNew, "用默认应用打开", modifier = Modifier.size(20.dp))
            }
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { vm.download(context) }, modifier = Modifier.size(44.dp)) {
                Icon(BrandyIcons.Download, "下载到设备", modifier = Modifier.size(20.dp))
            }
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { showActions = true }, modifier = Modifier.size(44.dp)) {
                Icon(BrandyIcons.MoreVert, "文件详情与操作", modifier = Modifier.size(20.dp))
            }
        },
        overlay = {
            if (vm.error != null || vm.notice.isNotBlank()) {
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 58.dp),
                ) {
                    vm.error?.let { InlineNotice(it, isError = true) }
                    if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
                }
            }
        },
    ) {
        DrivePreview(
            item = item,
            http = container.api.http,
            onClose = ::handleBack,
            onDownload = { vm.download(context) },
            onOpenWithDefaultApp = { launchExternal(previewSource, item.name, item.size, false) },
            onChromeVisibilityChanged = { showTopBar = it },
            onMinimizeToFloat = ::minimizeAndBack,
        )
    }
    if (showActions) {
        FloatingBottomSheet(onDismissRequest = { showActions = false }, sheetState = rememberFloatingBottomSheetState()) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = handleTopInset, bottom = 16.dp)) {
                Text(item.name, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
                Text(driveMetadata(item), Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SheetAction(BrandyIcons.OpenInNew, "用默认应用打开") {
                    showActions = false
                    launchExternal(previewSource, item.name, item.size, false)
                }
                SheetAction(BrandyIcons.Share, "选择其他应用打开") {
                    showActions = false
                    launchExternal(previewSource, item.name, item.size, true)
                }
                if (fileType.isMedia) {
                    SheetAction(BrandyIcons.SouthWest, "收起为应用内悬浮窗") {
                        showActions = false
                        minimizeAndBack()
                    }
                }
                SheetAction(BrandyIcons.Edit, "重命名") { showActions = false; renameInput = item.name; renaming = true }
                SheetAction(BrandyIcons.Copy, "复制分享链接") { showActions = false; vm.share() }
                SheetAction(BrandyIcons.Send, "发送给好友") { showActions = false; choosingFriend = true }
                SheetAction(BrandyIcons.FolderMove, "移动到…") { showActions = false; onPicker("move", item.id) }
                SheetAction(BrandyIcons.FolderCopy, "复制到…") { showActions = false; onPicker("copy", item.id) }
                SheetAction(BrandyIcons.Close, "退出并关闭预览") {
                    showActions = false
                    container.previewSession.dismissAndClose(stopMedia = true)
                    onBack()
                }
                SheetAction(BrandyIcons.Trash, "移到回收站", danger = true) { showActions = false; deleting = true }
            }
        }
    }
    if (renaming) LiquidGlassAlertDialog(
        onDismissRequest = { renaming = false }, title = { Text("重命名") },
        text = { FormTextField(renameInput, { renameInput = it }, "新名称") },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { renaming = false; vm.rename(renameInput.trim()) }, enabled = renameInput.isNotBlank()) { Text("保存") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { renaming = false }) { Text("取消") } },
    )
    if (deleting) ConfirmDialog("移到回收站", "删除后可在回收站中恢复。", "移到回收站", { deleting = false; vm.delete(onDeleted) }, { deleting = false }, danger = true)
    if (choosingFriend) {
        FriendPickerSheet(item.name, vm.friends.orEmpty(), { _, friend -> vm.shareToFriend(friend) }, item) { choosingFriend = false }
    }
}

@Composable
fun DrivePickerScreen(container: AppContainer, operation: String, itemId: String, onBack: () -> Unit) {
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
    DetailPage(
        title = title,
        onBack = goUp,
        bottomBar = {
            FloatingPrimaryActionButton(
                text = if (operation == "move") "移动到这里" else "复制到这里",
                onClick = {
                    if (busy) return@FloatingPrimaryActionButton
                    busy = true
                    scope.launch {
                        try {
                            val target = path.lastOrNull()?.first ?: "root"
                            if (operation == "move") container.service.moveItems(listOf(itemId), target) else container.service.copyItems(listOf(itemId), target)
                            onBack()
                        } catch (e: ApiException) { error = e.message ?: "操作失败" } finally { busy = false }
                    }
                },
                enabled = !busy,
                loading = busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            )
        },
    ) { padding ->
        val list = folders
        val topInset = padding.calculateTopPadding()
        val bottomInset = padding.calculateBottomPadding()
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = topInset, bottom = bottomInset + 92.dp),
        ) {
            item(key = "header") {
                Column {
                    error?.let { InlineNotice(it, isError = true) }
                    Text(
                        "目标：" + (if (path.isEmpty()) "云盘根目录" else path.joinToString(" / ") { it.second }),
                        Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            when {
                list == null && error == null -> item(key = "loading") { LoadingView(Modifier.height(240.dp)) }
                list != null && list.isEmpty() -> item(key = "empty") { EmptyView("没有子文件夹", "可以直接选择当前目录") }
                else -> items(list.orEmpty(), key = { it.id }) { folder ->
                    ListItem(
                        content = { Text(folder.name) },
                        leadingContent = { Icon(BrandyIcons.Folder, null, tint = MaterialTheme.colorScheme.primary) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        onClick = { path = path + (folder.id to folder.name) },
                    )
                }
            }
        }
    }
}
