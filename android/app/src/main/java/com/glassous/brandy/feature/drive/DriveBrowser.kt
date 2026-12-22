package com.glassous.brandy.feature.drive

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.data.model.DiskUsageDto
import com.glassous.brandy.data.model.Times
import com.glassous.brandy.navigation.BrandyOrigins
import com.glassous.brandy.ui.components.*
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.formatTime
import com.glassous.brandy.ui.icons.AnimatedGridListIcon
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.brandy.ui.theme.LocalBrandyExtendedColors
import com.glassous.glescompose.navigation.SecondarySharedOrigin
import com.glassous.glescompose.navigation.SharedCardOriginContainer
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal enum class DriveSort(val label: String) {
    Recent("最近修改"), Name("文件名称"), Size("文件大小"),
}

internal fun driveItems(items: List<DiskItemDto>, query: String, order: DriveSort): List<DiskItemDto> {
    val term = query.trim()
    val filtered = if (term.isEmpty()) items else items.filter { it.name.contains(term, ignoreCase = true) }
    val foldersFirst = compareByDescending<DiskItemDto> { it.type == "folder" }
    val comparator = when (order) {
        DriveSort.Recent -> {
            val times = filtered.associateWith { Times.parse(it.updatedAt.ifBlank { it.createdAt }) }
            foldersFirst.thenByDescending { times[it] }
        }
        DriveSort.Name -> foldersFirst
        DriveSort.Size -> foldersFirst.thenByDescending { it.size }
    }
    return filtered.sortedWith(comparator.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}

internal fun driveIcon(item: DiskItemDto) = if (item.type == "folder") BrandyIcons.FolderFilled
else when (previewType(item.name)) {
    PreviewType.Image, PreviewType.Svg -> BrandyIcons.Image
    PreviewType.Video -> BrandyIcons.Video
    PreviewType.Audio -> BrandyIcons.Audio
    PreviewType.Pdf -> BrandyIcons.Pdf
    PreviewType.Archive -> BrandyIcons.FolderFilled
    PreviewType.Docx, PreviewType.Xlsx, PreviewType.Pptx, PreviewType.Epub,
    PreviewType.Font, PreviewType.Calendar, PreviewType.Contact, PreviewType.Lyrics,
    PreviewType.Html, PreviewType.Markdown, PreviewType.Csv, PreviewType.Code, PreviewType.Text -> BrandyIcons.FileText
    PreviewType.Other -> BrandyIcons.File
}

internal fun driveMetadata(item: DiskItemDto) = listOf(
    if (item.type == "folder") "文件夹" else formatFileSize(item.size).ifBlank { "0 B" },
    formatTime(Times.parse(item.updatedAt.ifBlank { item.createdAt })),
).filter(String::isNotBlank).joinToString(" · ")

@Composable
internal fun DriveOverview(
    usage: DiskUsageDto?, onShares: () -> Unit, onOffline: () -> Unit,
    onTransfer: () -> Unit, onTrash: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (usage != null) {
            val ratio = (usage.usedSpace.toFloat() / usage.limitSpace.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val color = when {
                usage.overSpace > 0 || ratio > .95f -> colors.error
                ratio > .8f -> LocalBrandyExtendedColors.current.warning
                else -> colors.primary
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer)))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("已用空间", style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
                        if (usage.level == "vip") VipBadge(state = VipBadgeState.Active, compact = true)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(formatFileSize(usage.usedSpace).ifBlank { "0 B" }, color = colors.onPrimaryContainer,
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("  /  " + formatFileSize(usage.limitSpace).ifBlank { "0 B" },
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    if (usage.overSpace > 0L) {
                        Text("已超出配额 ${formatFileSize(usage.overSpace)}", color = colors.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { ratio }, modifier = Modifier.size(60.dp),
                        color = color, trackColor = colors.onPrimaryContainer.copy(alpha = .10f), strokeWidth = 5.dp)
                    Icon(BrandyIcons.Cloud, null, Modifier.size(30.dp), tint = color)
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            DriveShortcut(BrandyOrigins.DriveShares, "我的分享", BrandyIcons.Share, colors.primary, onShares)
            DriveShortcut(BrandyOrigins.DriveOffline, "离线下载", BrandyIcons.CloudDownload, LocalBrandyExtendedColors.current.success, onOffline)
            DriveShortcut(BrandyOrigins.DriveTransfer, "转存分享", BrandyIcons.FolderCopy, colors.tertiary, onTransfer)
            DriveShortcut(BrandyOrigins.DriveTrash, "回收站", BrandyIcons.Trash, colors.secondary, onTrash)
        }
    }
}

@Composable
private fun RowScope.DriveShortcut(origin: SecondarySharedOrigin, label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    SharedCardOriginContainer(origin, RoundedCornerShape(origin.cornerRadius), Modifier.weight(1f)) { title ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(46.dp).background(tint.copy(alpha = .10f), RoundedCornerShape(16.dp))
                .padding(11.dp), tint = tint)
            Text(label, title, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun DriveBrowser(
    items: List<DiskItemDto>?, query: String, selected: Set<String>, bottomPadding: Dp,
    onOpen: (DiskItemDto) -> Unit, onSelect: (String) -> Unit, onMore: (DiskItemDto) -> Unit,
    onUpload: () -> Unit, topPadding: Dp = 6.dp, header: @Composable () -> Unit,
) {
    var grid by rememberSaveable { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(DriveSort.Recent) }
    val visible = remember(items, order, query) { items?.let { driveItems(it, query, order) } }
    val state = rememberLazyGridState()
    val fullLine: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    var previousQuery by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (previousQuery != query) state.scrollToItem(0)
        previousQuery = query
    }
    LazyVerticalGrid(
        columns = if (grid) GridCells.Adaptive(150.dp) else GridCells.Fixed(1),
        state = state, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(if (grid) 12.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = fullLine) { header() }
        if (visible == null) return@LazyVerticalGrid
        item(span = fullLine) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (query.isBlank()) "全部文件" else "搜索结果", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text("  ${visible.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Box {
                    var menu by remember { mutableStateOf(false) }
                    TextButton(onClick = { menu = true }) {
                        Text(order.label)
                        Icon(BrandyIcons.ExpandMore, null, Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DriveSort.entries.forEach { choice ->
                            DropdownMenuItem(text = { Text(choice.label) }, onClick = {
                                order = choice
                                state.requestScrollToItem(0)
                                menu = false
                            })
                        }
                    }
                }
                IconButton(onClick = { grid = !grid }) {
                    AnimatedGridListIcon(grid = grid)
                }
            }
        }
        if (visible.isEmpty()) item(span = fullLine) {
            if (query.isBlank()) EmptyView("这里还是空的", "上传文件或新建文件夹开始整理内容", "上传文件", onUpload)
            else EmptyView("没有匹配的文件", "试试其他文件名")
        }
        items(visible, key = { it.id }) { entry ->
            val checked = entry.id in selected
            SharedCardOriginContainer(BrandyOrigins.driveItem(entry.id), RoundedCornerShape(16.dp)) { title ->
                val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                    .combinedClickable(
                        onClick = { if (selected.isEmpty()) onOpen(entry) else onSelect(entry.id) },
                        onLongClick = { onSelect(entry.id) },
                    )
                Column(card) {
                    if (grid) DriveTile(entry, Modifier.fillMaxWidth().height(110.dp), true)
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (!grid) {
                            DriveTile(entry, Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)), false)
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(entry.name, title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(driveMetadata(entry), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (selected.isNotEmpty()) Checkbox(checked = checked, onCheckedChange = { onSelect(entry.id) })
                        else IconButton(onClick = { onMore(entry) }) { Icon(BrandyIcons.MoreVert, "更多操作", Modifier.size(20.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DriveTile(item: DiskItemDto, modifier: Modifier, grid: Boolean) {
    val colors = MaterialTheme.colorScheme
    val type = previewType(item.name)
    val folder = item.type == "folder"
    val tint = when {
        folder -> LocalBrandyExtendedColors.current.warning
        type == PreviewType.Pdf -> colors.error
        type == PreviewType.Audio || type == PreviewType.Video -> colors.tertiary
        type == PreviewType.Image -> LocalBrandyExtendedColors.current.success
        else -> colors.primary
    }
    Box(modifier.background(tint.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
        var loaded by remember(item.url) { mutableStateOf(false) }
        if (!loaded) Icon(driveIcon(item), null, Modifier.size(if (grid) 48.dp else 26.dp), tint = tint)
        // No server thumbnails. Never fetch entire videos or large originals while scrolling.
        if (!folder && type == PreviewType.Image && item.size in 1..(4L * 1024 * 1024) && item.url.toHttpUrlOrNull() != null) {
            AsyncImage(item.url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                onSuccess = { loaded = true }, onError = { loaded = false })
        }
    }
}
