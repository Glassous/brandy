package com.glassous.brandy.feature.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.data.repository.BrandyService
import com.glassous.brandy.ui.components.SheetAction
import com.glassous.brandy.ui.formatFileSize
import com.glassous.glescompose.sheet.FloatingBottomSheet
import kotlinx.coroutines.CancellationException

@Composable
internal fun ChatAttachmentSheet(
    service: BrandyService,
    onDismiss: () -> Unit,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit,
    onPickCloud: (List<DiskItemDto>) -> Unit,
    onCreateGame: ((String) -> Unit)? = null,
) {
    var showCloud by remember { mutableStateOf(false) }
    var showGames by remember { mutableStateOf(false) }
    FloatingBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = handleTopInset + 6.dp),
        ) {
            when {
                showCloud -> ChatCloudPicker(service, onBack = { showCloud = false }, onPick = onPickCloud)
                showGames && onCreateGame != null -> Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { showGames = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                        Text("发起小游戏", style = MaterialTheme.typography.titleMedium)
                    }
                    SheetAction(Icons.Outlined.SportsEsports, "石头剪刀布（三局两胜）", containerColor = Color.Transparent) { onCreateGame("rps") }
                    SheetAction(Icons.Outlined.SportsEsports, "掷骰子比大小（三局两胜）", containerColor = Color.Transparent) { onCreateGame("dice") }
                    SheetAction(Icons.Outlined.SportsEsports, "随机小游戏", containerColor = Color.Transparent) { onCreateGame("random") }
                }
                else -> Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                    SheetAction(Icons.Outlined.Image, "从相册选择图片或视频", containerColor = Color.Transparent, onClick = onPickPhotos)
                    SheetAction(Icons.Outlined.AttachFile, "从本地选择文件", containerColor = Color.Transparent, onClick = onPickFiles)
                    SheetAction(Icons.Outlined.CloudQueue, "从 Brandy 云盘选择", containerColor = Color.Transparent) { showCloud = true }
                    if (onCreateGame != null) {
                        SheetAction(Icons.Outlined.SportsEsports, "发起小游戏", containerColor = Color.Transparent) { showGames = true }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatCloudPicker(service: BrandyService, onBack: () -> Unit, onPick: (List<DiskItemDto>) -> Unit) {
    var path by remember { mutableStateOf(emptyList<DiskItemDto>()) }
    var selected by remember { mutableStateOf(emptyMap<String, DiskItemDto>()) }
    var entries by remember { mutableStateOf(emptyList<DiskItemDto>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val folder = path.lastOrNull()

    LaunchedEffect(service, folder?.id, reload) {
        loading = true
        try {
            entries = service.diskItems(folder?.id).filter { it.id.isNotBlank() }.distinctBy { it.id }
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            entries = emptyList()
            error = e.message ?: "加载云盘失败"
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                if (path.isEmpty()) onBack() else {
                    loading = true
                    path = path.dropLast(1)
                }
            }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, if (path.isEmpty()) "返回附件来源" else "返回上一级") }
            Column(Modifier.weight(1f)) {
                Text("Brandy 云盘", style = MaterialTheme.typography.titleMedium)
                Text(folder?.name ?: "根目录", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        when {
            loading -> Box(Modifier.fillMaxWidth().heightIn(min = 132.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
            error != null -> Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { reload++ }) { Text("重新加载") }
            }
            entries.isEmpty() -> Text("此文件夹为空", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> key(folder?.id) {
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 300.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(entries, key = { it.id }) { entry ->
                        val isFolder = entry.type == "folder"
                        val isSelectable = entry.type == "file" && entry.url.isNotBlank()
                        val checked = entry.id in selected
                        val toggle = {
                            selected = if (checked) selected - entry.id else selected + (entry.id to entry)
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = isFolder || isSelectable) {
                                if (isFolder) {
                                    loading = true
                                    path = path + entry
                                } else toggle()
                            }.padding(horizontal = 10.dp, vertical = 6.dp).heightIn(min = 40.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (isFolder) Icons.Outlined.Folder else Icons.Outlined.Description, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!isFolder) Text(
                                    if (isSelectable) formatFileSize(entry.size) else "文件暂不可用",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isSelectable) Checkbox(checked = checked, onCheckedChange = { toggle() })
                        }
                    }
                }
            }
        }
        TextButton(shapes = ButtonDefaults.shapes(), onClick = { onPick(selected.values.toList()) }, enabled = selected.isNotEmpty(), modifier = Modifier.align(Alignment.End).padding(top = 6.dp)) {
            Text(if (selected.isEmpty()) "添加附件" else "添加 ${selected.size} 个附件")
        }
    }
}
