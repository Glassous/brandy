package com.glassous.brandy.feature.transfer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glassous.brandy.AppContainer
import com.glassous.brandy.navigation.BrandyOrigins
import com.glassous.brandy.ui.components.BrandyPageTopBar
import com.glassous.brandy.ui.components.ConfirmDialog
import com.glassous.brandy.ui.components.FormTextField
import com.glassous.brandy.ui.components.InlineNotice
import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.components.TopBarActionButton
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.glass.*
import com.glassous.glescompose.motion.GlesMotion
import com.glassous.glescompose.motion.pressClickable
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState
import com.glassous.glescompose.topbar.*
import kotlinx.coroutines.launch

@Composable
internal fun TransferPage(
    container: AppContainer,
    visible: Boolean,
    bottomPadding: Dp,
    onOpenHistory: () -> Unit = {},
    onPreview: (TransferFile) -> Unit = {},
) {
    val host = container.transfer
    val ui by host.state.collectAsStateWithLifecycle()
    var selecting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) host.files(it)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val colors = MaterialTheme.colorScheme
    val top = pageTopBarTopPadding(extra = 8.dp)
    val target = ui.targets.firstOrNull { it.id == ui.selected }
    val invites = ui.rows.filter { it.phase == Phase.Invite }
    val active = ui.rows.filter { it.phase != Phase.Invite && !it.phase.terminal }
    val historyCount = ui.rows.count { it.phase != Phase.Invite }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val rotation = remember { Animatable(0f) }
    val refresh = {
        host.refresh()
        scope.launch { rotation.animateTo(rotation.value + 360f, tween(560, easing = GlesMotion.StandardEasing)) }
        Unit
    }
    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        host.refresh()
        val context = container.appContext
        val prefs = context.getSharedPreferences("transfer", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("asked", false) &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean("asked", true).apply()
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(invites.firstOrNull()?.id, visible) {
        if (visible && invites.isNotEmpty()) listState.animateScrollToItem(0)
    }
    var lastSent by remember { mutableStateOf(ui.rows.firstOrNull { it.outgoing }?.id) }
    val sending = ui.rows.firstOrNull { it.outgoing }
    LaunchedEffect(sending?.id) {
        if (visible && sending != null && sending.id != lastSent && !sending.phase.terminal && invites.isEmpty()) {
            listState.animateScrollToItem(if (ui.notice.isBlank()) 2 else 3)
        }
        lastSent = sending?.id
    }
    PageBackdropBox(modifier = Modifier.fillMaxSize().background(colors.background), topBar = {
        BrandyPageTopBar(title = "文件传输", onBack = null, actions = {
            TopBarActionButton(onClick = refresh) {
                Icon(BrandyIcons.Refresh, "刷新设备和好友", Modifier.size(20.dp).graphicsLayer { rotationZ = rotation.value })
            }
        })
    }) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = top, bottom = bottomPadding + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ui.notice.isNotBlank()) item { InlineNotice(ui.notice, isError = true, onRetry = refresh) }
            items(invites, key = { it.id }) { row ->
                TaskCard(row, host, Modifier.animateItem(), onPreview, { cancelling = row.id })
            }
            item("device") {
                val online = ui.online || ui.targets.isNotEmpty()
                val status = when { ui.online -> "本机在线"; online -> "仅局域网"; else -> "正在连接" }
                val tint by animateColorAsState(if (online) colors.primaryContainer else colors.surfaceContainerHigh, label = "presence")
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(tint, colors.secondaryContainer)),
                    RoundedCornerShape(28.dp)).padding(16.dp)) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).pressClickable { editing = true },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        BadgeIcon(BrandyIcons.Smartphone, true)
                        Column(Modifier.weight(1f)) {
                            Text(ui.deviceName.ifBlank { "本机" }, style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            AnimatedContent("$status  ·  ${ui.targets.count { !it.id.startsWith('f') }} 台其他设备在线", label = "deviceCount") {
                                Text(it, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Icon(BrandyIcons.Edit, "修改本机昵称", Modifier.padding(8.dp).size(19.dp))
                    }
                    HorizontalDivider(Modifier.padding(vertical = 13.dp), color = colors.outline.copy(alpha = .18f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("常驻接收", style = MaterialTheme.typography.titleSmall)
                            Text(if (ui.standby) "通知栏保持接收，可能增加耗电" else "关闭时请保持应用在前台", style = MaterialTheme.typography.bodySmall)
                        }
                        val backdrop = rememberSolidColorBackdrop(colors.secondaryContainer)
                        CompositionLocalProvider(LocalPageContentBackdrop provides backdrop) {
                            LiquidGlassSwitch(checked = ui.standby, onCheckedChange = host::standby)
                        }
                    }
                }
            }
            item("compose") {
                Surface(shape = RoundedCornerShape(26.dp), color = colors.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().animateContentSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("发送到", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleMedium)
                        AnimatedContent(target, label = "recipient") {
                            LineItem(it?.glyph() ?: BrandyIcons.Devices, it?.label ?: "选择接收方",
                                it?.detail ?: "我的设备或好友", { host.refresh(); selecting = true }) {
                                Icon(BrandyIcons.ChevronRight, null)
                            }
                        }
                        val pick = { picker.launch(arrayOf("*/*")) }
                        val shape = RoundedCornerShape(20.dp)
                        Column(Modifier.fillMaxWidth().clip(shape).background(colors.surfaceContainer)
                            .pressClickable(onClick = pick).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            AnimatedContent(ui.files.isEmpty(), label = "chooseFiles") { empty ->
                                if (empty) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(BrandyIcons.FolderAdd, null, Modifier.size(36.dp), tint = colors.primary)
                                    Text("选择文件", color = colors.primary, style = MaterialTheme.typography.titleSmall)
                                    Text("可多选 · 不占用云盘空间", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                } else Text("已选 ${ui.files.size} 个文件  ·  重新选择", color = colors.primary)
                            }
                        }
                        AnimatedVisibility(ui.files.isNotEmpty()) {
                            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 224.dp)) {
                                itemsIndexed(ui.files, key = { _, f -> f.source }) { i, file ->
                                    FileLine(file, Modifier.animateItem(), onPreview) {
                                        IconButton(onClick = { host.removeFile(i) }, shapes = IconButtonDefaults.shapes()) {
                                            Icon(BrandyIcons.Close, "移除 ${file.name}", Modifier.size(19.dp))
                                        }
                                    }
                                }
                            }
                        }
                        Button(onClick = { host.send() }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            enabled = ui.files.isNotEmpty() && target != null && !ui.sending, shapes = ButtonDefaults.shapes()) {
                            Icon(BrandyIcons.Send, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(9.dp))
                            val label = if (ui.sending) "查找在线设备…" else if (ui.files.isEmpty()) "发送文件"
                                else (if (target?.id?.startsWith('f') == true) "发送邀请" else "发送") +
                                    " · " + formatFileSize(ui.files.sumOf { it.size })
                            AnimatedContent(label, label = "sendSize") { Text(it) }
                        }
                    }
                }
            }
            item("activeHeader") {
                Text("正在传输", Modifier.padding(start = 5.dp, top = 4.dp), style = MaterialTheme.typography.titleMedium)
            }
            if (active.isEmpty()) item("emptyActive") {
                Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLow, modifier = Modifier.fillMaxWidth().animateItem()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 22.dp, horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(BrandyIcons.Transfer, null, Modifier.size(32.dp), tint = colors.primary)
                        Text("暂无正在传输的文件", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
            items(active, key = { it.id }) { row ->
                TaskCard(row, host, Modifier.animateItem(), onPreview, { cancelling = row.id })
            }
            item("historyEntry") {
                SharedCardOriginContainer(
                    origin = BrandyOrigins.TransferHistory,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { _ ->
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        LineItem(
                            icon = BrandyIcons.History,
                            title = "传输记录",
                            detail = if (historyCount > 0) "共 $historyCount 条记录 · 支持按状态与文件类型筛选" else "查看全部历史记录与筛选",
                            click = onOpenHistory,
                        ) {
                            Icon(BrandyIcons.ChevronRight, null, tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Text("接收位置 · 下载 / Brandy", Modifier.padding(6.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
        }
    }
    if (selecting) DeviceSheet(ui) { id ->
        if (id != null) host.select(id)
        selecting = false
    }
    if (editing) {
        var name by remember { mutableStateOf(ui.nickname) }
        LiquidGlassAlertDialog(onDismissRequest = { editing = false }, title = { Text("本机昵称") },
            text = { Column {
                FormTextField(name, { if (it.length <= 20) name = it }, "例如：随身手机", Modifier.fillMaxWidth())
                Text("仅同账号设备可见，留空恢复默认名称。", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
            } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("取消") } },
            confirmButton = { TextButton(onClick = { host.rename(name); editing = false }) { Text("保存") } })
    }
    cancelling?.let { id ->
        ConfirmDialog("取消传输", "未完成的部分将被清理，已保存的文件会保留。", "取消传输",
            { host.command("cancel", id); cancelling = null }, { cancelling = null }, danger = true)
    }
}

@Composable
internal fun Segments(options: List<Pair<String, String>>, selected: String, choose: (String) -> Unit) {
    val color = MaterialTheme.colorScheme.surfaceContainerLow
    val backdrop = rememberSolidColorBackdrop(color)
    CompositionLocalProvider(LocalPageContentBackdrop provides backdrop) {
        LiquidGlassSegmentedControl(options = options, selected = selected, onSelect = choose,
            modifier = Modifier.fillMaxWidth().background(color, CircleShape))
    }
}

private fun Destination.glyph() = when {
    id.startsWith('f') -> BrandyIcons.User
    "手机" in label -> BrandyIcons.Smartphone
    "网页" in label -> BrandyIcons.Globe
    else -> BrandyIcons.Laptop
}

@Composable
private fun DeviceSheet(ui: TransferState, close: (String?) -> Unit) {
    var group by remember { mutableStateOf(if (ui.selected?.startsWith('f') == true) "friend" else "mine") }
    var search by remember { mutableStateOf("") }
    val sheet = rememberFloatingBottomSheetState()
    FloatingBottomSheet(onDismissRequest = { close(null) }, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().padding(top = handleTopInset, start = 16.dp, end = 16.dp)) {
            Text("选择接收方", Modifier.padding(14.dp), style = MaterialTheme.typography.titleMedium)
            Segments(listOf("mine" to "我的设备", "friend" to "好友"), group) { group = it }
            AnimatedVisibility(group == "friend") {
                FormTextField(search, { search = it }, "搜索好友", Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            AnimatedContent(group, label = "peerGroup") { key ->
                val mine = key == "mine"
                val peers = ui.targets.filter { if (mine) !it.id.startsWith('f') else it.id.startsWith('f') && it.label.contains(search, true) }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp), contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp)) {
                    if (peers.isEmpty()) item {
                        Text(when { mine -> "还没发现其他设备。请在另一台设备上打开 Brandy 并登录同一账号。"
                            !ui.online -> "好友传输需要联网"; else -> "没有匹配的好友" },
                            Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(peers, key = { it.id }) { peer ->
                        Box(Modifier.animateItem()) {
                            LineItem(peer.glyph(), peer.label, peer.detail, { close(peer.id) }) {
                                if (peer.id == ui.selected) Icon(BrandyIcons.CheckCircle, "已选择", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BadgeIcon(glyph: ImageVector, round: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(44.dp).background(if (round) colors.surface.copy(alpha = .64f) else colors.primaryContainer,
        if (round) CircleShape else RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
        Icon(glyph, null, Modifier.size(24.dp), tint = colors.primary)
    }
}

@Composable
internal fun LineItem(icon: ImageVector, title: String, detail: String, click: (() -> Unit)?, trailing: @Composable () -> Unit) {
    val interaction = if (click != null) Modifier.pressClickable(onClick = click) else Modifier
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).then(interaction).padding(9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BadgeIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
internal fun FileLine(file: TransferFile, modifier: Modifier, preview: (TransferFile) -> Unit, trailing: @Composable () -> Unit = {}) {
    val kind = file.previewType()
    val canPreview = file.source.isNotBlank() && kind != PreviewType.Other
    val icon = when (kind.historyCategory()) {
        PreviewType.Image -> BrandyIcons.Image
        PreviewType.Video -> BrandyIcons.Video
        PreviewType.Audio -> BrandyIcons.Audio
        PreviewType.Pdf -> BrandyIcons.Pdf
        PreviewType.Text -> BrandyIcons.FileText
        else -> BrandyIcons.File
    }
    Box(modifier) {
        LineItem(icon, file.name, formatFileSize(file.size) + if (canPreview) " · 点击预览" else "",
            if (canPreview) ({ preview(file) }) else null) { trailing() }
    }
}

@Composable
internal fun TaskCard(row: TransferRow, host: TransferHost, modifier: Modifier, preview: (TransferFile) -> Unit, cancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val invite = row.phase == Phase.Invite
    val running = row.phase.busy || row.phase == Phase.Paused
    val tint by animateColorAsState(when {
        invite -> colors.secondaryContainer
        row.phase == Phase.Failed -> colors.errorContainer
        else -> colors.surfaceContainerLow
    }, label = "taskSurface")
    val progress by animateFloatAsState((row.loaded.toFloat() / row.total.coerceAtLeast(1)).coerceIn(0f,1f),
        tween(440, easing = GlesMotion.StandardEasing), label = "bytesWritten")
    var expanded by rememberSaveable(row.id) { mutableStateOf(false) }
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = tint) {
        Column(Modifier.animateContentSize().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (row.outgoing) BrandyIcons.NorthEast else BrandyIcons.SouthWest, null, Modifier.size(18.dp), colors.primary)
                Text((if (row.outgoing) "发送至 " else "来自 ") + row.label, Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AnimatedContent(row.phase, label = "taskPhase") {
                    Text(it.label, color = colors.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
            val current = row.index.coerceAtMost(row.files.lastIndex)
            val indices = if (expanded || invite) row.files.indices else current..current
            for (i in indices) {
                val file = row.files[i]
                FileLine(if (row.outgoing) file else file.copy(source = row.savedUris.getOrNull(i).orEmpty()), Modifier, preview)
            }
            if (!invite && row.files.size > 1) TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "收起" else "查看全部 ${row.files.size} 个文件")
                val angle by animateFloatAsState(if (expanded) 180f else 0f, GlesMotion.springSnappy, label = "expand")
                Icon(BrandyIcons.ExpandMore, null, Modifier.graphicsLayer { rotationZ = angle })
            }
            if (running) {
                if (row.phase == Phase.Connecting || row.phase == Phase.Retry)
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                else LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            Text(buildList {
                if (running) add(formatFileSize(row.loaded) + " / " + formatFileSize(row.total))
                else if (row.files.size > 1) add("共 " + formatFileSize(row.total))
                if (row.route.isNotEmpty()) add(row.route)
                if (row.speed > 0 && row.phase == Phase.Moving) {
                    add(formatFileSize(row.speed) + "/s")
                    add("约剩 ${(row.total - row.loaded) / row.speed} 秒")
                }
                if (row.saved.isNotEmpty()) add(if (row.saved.size == 1) row.saved.first() else "已保存 ${row.saved.size} 个文件")
                if (row.note.isNotEmpty()) add(row.note)
            }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            AnimatedVisibility(!row.phase.terminal) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (invite) {
                        Button(onClick = { host.command("accept", row.id) }, shapes = ButtonDefaults.shapes()) { Text("接收") }
                        TextButton(onClick = { host.command("reject", row.id) }) { Text("拒绝") }
                    } else {
                        if (running) {
                            val paused = row.phase == Phase.Paused
                            FilledTonalButton(onClick = { host.command(if (paused) "resume" else "pause", row.id) },
                                shapes = ButtonDefaults.shapes()) {
                                AnimatedContent(paused, label = "pause") { Text(if (it) "继续" else "暂停") }
                            }
                        }
                        TextButton(onClick = cancel) { Text("取消") }
                    }
                }
            }
        }
    }
}
