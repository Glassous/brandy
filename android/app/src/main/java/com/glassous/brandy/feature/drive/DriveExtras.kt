package com.glassous.brandy.feature.drive

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glassous.brandy.AppContainer
import com.glassous.brandy.core.network.ApiException
import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.data.model.ShareDto
import com.glassous.brandy.data.model.Times
import com.glassous.brandy.data.model.UrlTransferTask
import com.glassous.brandy.ui.appViewModel
import com.glassous.brandy.ui.components.BrandyGlassInfoBanner
import com.glassous.brandy.ui.components.BrandyGlassPillChip
import com.glassous.brandy.ui.components.BrandySpecularGlassCard
import com.glassous.brandy.ui.components.ConfirmDialog
import com.glassous.brandy.ui.components.DetailPage
import com.glassous.brandy.ui.components.EmptyView
import com.glassous.brandy.ui.components.ErrorView
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.LoadingView
import com.glassous.brandy.ui.components.PrimaryActionButton
import com.glassous.brandy.ui.components.TopBarTextActionButton
import com.glassous.brandy.ui.icons.BrandyIcons
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.formatFullTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private class TrashViewModel(private val container: AppContainer) : ViewModel() {
    var items by mutableStateOf<List<DiskItemDto>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    init { refresh() }
    fun refresh() {
        viewModelScope.launch {
            try { items = container.service.trash().items; error = null }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载回收站失败" }
        }
    }
    private fun act(message: String, block: suspend () -> Unit) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            try { block(); notice = message; error = null; refresh() }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "操作失败" }
            finally { busy = false }
        }
    }
    fun restore(id: String) = act("已恢复") { container.service.restoreTrash(id) }
    fun delete(id: String) = act("已彻底删除") { container.service.deleteTrash(id) }
    fun clear() = act("回收站已清空") { container.service.clearTrash() }
}

@Composable
fun DriveTrashScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = appViewModel { TrashViewModel(it) }
    var deleteTarget by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    var confirmClear by androidx.compose.runtime.remember { mutableStateOf(false) }
    DetailPage(title = "回收站", onBack = onBack, actions = {
        TopBarTextActionButton(
            text = "清空",
            onClick = { confirmClear = true },
            enabled = vm.items?.isNotEmpty() == true,
        )
    }) { padding ->
        val items = vm.items
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            if (vm.notice.isNotBlank()) item(key = "notice") { InlineNotice(vm.notice) }
            vm.error?.let { err -> item(key = "error") { InlineNotice(err, isError = true, onRetry = vm::refresh) } }
            when {
                items == null && vm.error != null -> item(key = "err-view") { ErrorView(vm.error ?: "", vm::refresh, Modifier.height(280.dp)) }
                items == null -> item(key = "loading") { LoadingView(Modifier.height(240.dp)) }
                items.isEmpty() -> item(key = "empty") { EmptyView("回收站是空的") }
                else -> items(items, key = { it.id }) { item ->
                    ListItem(
                        content = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(listOf(formatFileSize(item.size), item.deletedAt?.let { "删除于 " + formatFullTime(Times.parse(it)) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        trailingContent = {
                            Row {
                                TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.restore(item.id) }, enabled = !vm.busy) { Text("恢复") }
                                TextButton(shapes = ButtonDefaults.shapes(), onClick = { deleteTarget = item.id }, enabled = !vm.busy) { Text("删除", color = MaterialTheme.colorScheme.error) }
                            }
                        },
                    )
                }
            }
        }
    }
    deleteTarget?.let { id -> ConfirmDialog("彻底删除", "彻底删除后文件无法恢复。", "删除", { deleteTarget = null; vm.delete(id) }, { deleteTarget = null }, danger = true) }
    if (confirmClear) ConfirmDialog("清空回收站", "回收站中的所有文件都会被永久删除。", "清空", { confirmClear = false; vm.clear() }, { confirmClear = false }, danger = true)
}

private class SharesViewModel(private val container: AppContainer) : ViewModel() {
    var items by mutableStateOf<List<ShareDto>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    init { refresh() }
    fun refresh() {
        viewModelScope.launch {
            try { items = container.service.myShares(); error = null }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "加载分享失败" }
        }
    }
    fun copy(code: String) {
        val manager = container.appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("分享链接", "https://brandy.glassous.top/s/$code"))
        notice = "链接已复制"
    }
    fun cancel(id: String) {
        viewModelScope.launch {
            try { container.service.cancelShare(id); notice = "分享已取消"; refresh() }
            catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "取消失败" }
        }
    }
}

@Composable
fun DriveSharesScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = appViewModel { SharesViewModel(it) }
    var cancelTarget by androidx.compose.runtime.remember { mutableStateOf<ShareDto?>(null) }
    DetailPage(title = "我的分享", onBack = onBack) { padding ->
        val items = vm.items
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            if (vm.notice.isNotBlank()) item(key = "notice") { InlineNotice(vm.notice) }
            vm.error?.let { err -> item(key = "error") { InlineNotice(err, isError = true, onRetry = vm::refresh) } }
            when {
                items == null && vm.error == null -> item(key = "loading") { LoadingView(Modifier.height(240.dp)) }
                items == null -> Unit
                items.isEmpty() -> item(key = "empty") { EmptyView("还没有分享", "在文件详情中选择“复制分享链接”即可创建分享") }
                else -> items(items, key = { it.id }) { share ->
                    BrandySpecularGlassCard(
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (share.hasPassword) {
                                        Icon(BrandyIcons.Lock, "提取码保护", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
                                    }
                                    Text(share.name.ifBlank { "未命名" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                }
                                Spacer(Modifier.height(4.dp))
                                val exp = share.expiresAt?.take(10)?.let { "至 $it" } ?: "永久有效"
                                val stats = "浏览 ${share.viewCount} · 转存 ${share.transferCount}"
                                Text(
                                    "${if (share.type == "folder") "文件夹" else "文件"} · ${formatFileSize(share.size)} · $exp",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "码 ${share.code} · $stats",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.copy(share.code) }) { Text("复制") }
                            TextButton(shapes = ButtonDefaults.shapes(), onClick = { cancelTarget = share }) { Text("取消", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
    cancelTarget?.let { share -> ConfirmDialog("取消分享", "取消后原链接将无法访问“${share.name}”。", "取消分享", { cancelTarget = null; vm.cancel(share.id) }, { cancelTarget = null }, danger = true) }
}

private class OfflineViewModel(private val container: AppContainer) : ViewModel() {
    var url by mutableStateOf("")
    var task by mutableStateOf<UrlTransferTask?>(null)
        private set
    var recentTasks by mutableStateOf<List<com.glassous.brandy.data.model.DiskTaskItemDto>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set

    init { refreshTasks() }

    fun refreshTasks() {
        viewModelScope.launch {
            runCatching { container.service.diskTasks() }.onSuccess { recentTasks = it }
        }
    }

    fun start() {
        val link = url.trim()
        if (link.isBlank() || busy) return
        viewModelScope.launch {
            busy = true
            notice = ""
            error = null
            try {
                val created = container.service.startUrlTransfer(link, "root")
                task = created
                url = ""
                notice = "离线下载任务已创建，文件会保存到云盘根目录"
                refreshTasks()
                val id = created.taskId
                if (id.isNotBlank()) {
                    while (true) {
                        delay(2000)
                        val latest = container.service.urlTransferStatus(id)
                        task = latest
                        when (latest.status) {
                            "completed" -> { notice = "离线下载完成"; refreshTasks(); break }
                            "error", "failed" -> { error = latest.errorMessage.ifBlank { "离线下载失败" }; refreshTasks(); break }
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "创建离线下载失败" }
            finally { busy = false }
        }
    }
}

@Composable
fun DriveOfflineScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = appViewModel { OfflineViewModel(it) }
    DetailPage(title = "离线下载", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding).padding(20.dp)) {
            Text("把下载直链交给服务端下载，完成后保存到云盘根目录。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            FormTextField(vm.url, { vm.url = it }, "下载链接", keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri)
            Spacer(Modifier.height(14.dp))
            PrimaryActionButton(if (vm.busy) "任务进行中…" else "开始离线下载", vm::start, enabled = vm.url.isNotBlank() && !vm.busy, loading = false)
            Spacer(Modifier.height(14.dp))
            if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
            vm.error?.let { InlineNotice(it, isError = true) }
            vm.task?.let { task ->
                val progress = (task.progress.coerceIn(0, 100)) / 100f
                BrandySpecularGlassCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("任务状态：" + when (task.status) { "completed" -> "已完成"; "error", "failed" -> "失败"; "pending", "queued" -> "排队中"; else -> "下载中" }, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(10.dp))
                        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Text("${task.progress.coerceIn(0, 100)}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (vm.recentTasks.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text("最近任务中心", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                vm.recentTasks.forEach { t ->
                    BrandySpecularGlassCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Text(t.filename.ifBlank { t.id }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(4.dp))
                            Text("${t.status} · ${t.progress}% · ${formatFileSize(t.size)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private class TransferViewModel(private val container: AppContainer) : ViewModel() {
    var input by mutableStateOf("")
    var password by mutableStateOf("")
    var needsPassword by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf("")
        private set
    fun submit() {
        val raw = input.trim().substringBefore("?").substringBefore("#")
        val code = (if (raw.contains("/s/")) raw.substringAfterLast("/s/") else raw).trim().trim('/')
        if (code.isBlank() || busy) return
        viewModelScope.launch {
            busy = true
            notice = ""
            error = null
            try {
                val info = container.service.shareInfo(code, password.trim())
                val locked = info["locked"] as? Boolean == true
                if (locked) {
                    needsPassword = true
                    error = if (password.isBlank()) "该分享已加密，请输入提取码" else "提取码不正确"
                    return@launch
                }
                val itemId = info["item_id"] as? String
                if (itemId.isNullOrBlank()) { error = "分享内容无效"; return@launch }
                container.service.transferShare(code, listOf(itemId), "root", password.trim())
                notice = "已转存到云盘根目录"
                input = ""
                password = ""
                needsPassword = false
            } catch (e: CancellationException) { throw e }
            catch (e: ApiException) { error = e.message ?: "转存失败" }
            finally { busy = false }
        }
    }
}

@Composable
fun DriveTransferScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = appViewModel { TransferViewModel(it) }
    DetailPage(title = "转存分享", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(padding).padding(20.dp)) {
            Text("粘贴分享码或完整分享链接，内容会保存到云盘根目录。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            FormTextField(vm.input, { vm.input = it }, "分享链接或分享码", keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri)
            if (vm.needsPassword) {
                Spacer(Modifier.height(12.dp))
                BrandyGlassInfoBanner(Modifier.fillMaxWidth()) {
                    Icon(BrandyIcons.Lock, null, tint = MaterialTheme.colorScheme.primary)
                    Text("检测到提取码保护，请补充提取码后重试", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                FormTextField(vm.password, { vm.password = it }, "提取码")
            }
            Spacer(Modifier.height(14.dp))
            PrimaryActionButton("转存到云盘", vm::submit, enabled = vm.input.isNotBlank() && !vm.busy, loading = vm.busy)
            Spacer(Modifier.height(14.dp))
            if (vm.notice.isNotBlank()) InlineNotice(vm.notice)
            vm.error?.let { InlineNotice(it, isError = true) }
        }
    }
}
