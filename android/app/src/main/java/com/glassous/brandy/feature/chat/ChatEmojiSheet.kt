package com.glassous.brandy.feature.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.glassous.brandy.data.model.StickerDto
import com.glassous.glescompose.dialog.LiquidGlassAlertDialog
import com.glassous.glescompose.emoji.EmojiPicker
import com.glassous.glescompose.sheet.FloatingBottomSheet

@Composable
internal fun ChatEmojiSheet(vm: ChatViewModel, onDismiss: () -> Unit, onAddSticker: () -> Unit) {
    var showPack by remember { mutableStateOf(false) }
    var requestedPack by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<StickerDto?>(null) }
    LaunchedEffect(showPack) {
        if (showPack && !requestedPack) {
            requestedPack = true
            vm.loadStickers()
        }
    }

    FloatingBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = handleTopInset + 6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ToggleButton(checked = !showPack, onCheckedChange = { showPack = false }, modifier = Modifier.weight(1f),
                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                    colors = emojiToggleColors()) { Text("Emoji") }
                ToggleButton(checked = showPack, onCheckedChange = { showPack = true }, modifier = Modifier.weight(1f),
                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                    colors = emojiToggleColors()) { Text("表情包") }
            }
            if (showPack) {
                ChatStickerPack(vm, onAddSticker, onSend = { sticker ->
                    vm.sendSticker(sticker.url)
                    onDismiss()
                }, onDelete = { deleteTarget = it })
            } else {
                EmojiPicker(
                    onEmojiSelected = vm::insertEmoji,
                    bottomContentPadding = 18.dp,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(274.dp),
                )
            }
        }
    }

    deleteTarget?.let { sticker ->
        LiquidGlassAlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除表情") },
            text = { Text("确定要从表情包中删除这个表情吗？") },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { deleteTarget = null; vm.deleteSticker(sticker.id) }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun emojiToggleColors() = ToggleButtonDefaults.colors(
    containerColor = Color.Transparent,
    checkedContainerColor = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    checkedContentColor = MaterialTheme.colorScheme.primary,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatStickerPack(
    vm: ChatViewModel,
    onAdd: () -> Unit,
    onSend: (StickerDto) -> Unit,
    onDelete: (StickerDto) -> Unit,
) {
    val list = vm.stickers
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            vm.stickerNotice.ifBlank { if (list.isNullOrEmpty()) "" else "点击发送 · 长按删除" },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (vm.stickerUploading || (vm.stickersLoading && list != null)) {
            LoadingIndicator(Modifier.size(20.dp))
        }
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = onAdd, enabled = !vm.stickerUploading) { Icon(Icons.Filled.Add, "添加表情包图片") }
    }
    // 表情包区域初始高度 = 48dp 标题行 + 234dp 内容区 = 282dp，与 Emoji 分支（8dp 间距 + 274dp 选择器）完全一致；
    // 表情较多时网格可向上扩展至 452dp，让 bottom sheet 进一步展开。
    when {
        vm.stickersLoading && list == null -> Box(Modifier.fillMaxWidth().heightIn(min = 234.dp), contentAlignment = Alignment.Center) {
            LoadingIndicator()
        }
        list == null -> Box(Modifier.fillMaxWidth().heightIn(min = 234.dp), contentAlignment = Alignment.Center) {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = vm::loadStickers) { Text("重新加载") }
        }
        list.isEmpty() -> Box(Modifier.fillMaxWidth().heightIn(min = 234.dp), contentAlignment = Alignment.Center) {
            Text("还没有自定义表情", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 64.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 234.dp, max = 452.dp),
            contentPadding = PaddingValues(start = 6.dp, top = 6.dp, end = 6.dp, bottom = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(list, key = { it.id }) { sticker ->
                AsyncImage(
                    model = sticker.url,
                    contentDescription = "发送表情包图片",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).combinedClickable(
                        onClick = { onSend(sticker) },
                        onLongClick = { onDelete(sticker) },
                        onLongClickLabel = "删除表情包图片",
                    ).padding(6.dp),
                )
            }
        }
    }
}
