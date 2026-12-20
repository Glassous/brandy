package com.glassous.brandy.feature.transfer

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glassous.brandy.AppContainer
import com.glassous.brandy.ui.components.ConfirmDialog
import com.glassous.brandy.ui.components.DetailPage
import com.glassous.brandy.ui.components.EmptyView
import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.components.TopBarTextActionButton
import com.glassous.brandy.ui.icons.BrandyIcons

internal enum class HistoryStatusFilter(val label: String) {
    All("全部"),
    Done("已完成"),
    Failed("失败"),
}

internal enum class HistoryTypeFilter(val label: String, val previewType: PreviewType?) {
    All("全部", null),
    Image("图片", PreviewType.Image),
    Video("视频", PreviewType.Video),
    Audio("音频", PreviewType.Audio),
    Pdf("PDF", PreviewType.Pdf),
    Text("文档", PreviewType.Text),
    Other("其他", PreviewType.Other),
}

internal fun TransferRow.matchesHistory(
    status: HistoryStatusFilter,
    type: HistoryTypeFilter,
): Boolean {
    if (phase == Phase.Invite) return false
    val statusMatches = when (status) {
        HistoryStatusFilter.All -> true
        HistoryStatusFilter.Done -> phase == Phase.Done
        HistoryStatusFilter.Failed -> phase.terminal && phase != Phase.Done
    }
    if (!statusMatches) return false
    val expected = type.previewType ?: return true
    return files.any { it.previewType().historyCategory() == expected }
}

@Composable
internal fun TransferHistoryScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onPreview: (TransferFile) -> Unit = {},
) {
    val host = container.transfer
    val ui by host.state.collectAsStateWithLifecycle()
    var statusName by rememberSaveable { mutableStateOf(HistoryStatusFilter.All.name) }
    var typeName by rememberSaveable { mutableStateOf(HistoryTypeFilter.All.name) }
    var clearing by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf<String?>(null) }

    val status = HistoryStatusFilter.entries.firstOrNull { it.name == statusName } ?: HistoryStatusFilter.All
    val fileType = HistoryTypeFilter.entries.firstOrNull { it.name == typeName } ?: HistoryTypeFilter.All
    val hasTerminal = ui.rows.any { it.phase.terminal }
    val filtered = remember(ui.rows, status, fileType) {
        ui.rows.filter { it.matchesHistory(status, fileType) }
    }

    DetailPage(
        title = "传输记录",
        onBack = onBack,
        actions = {
            if (hasTerminal) {
                TopBarTextActionButton(text = "清除", onClick = { clearing = true })
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("statusFilter") {
                Segments(
                    options = HistoryStatusFilter.entries.map { it.name to it.label },
                    selected = status.name,
                ) { statusName = it }
            }
            item("typeFilter") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(HistoryTypeFilter.entries, key = { it.name }) { option ->
                        val selected = option == fileType
                        val icon = when (option) {
                            HistoryTypeFilter.All -> null
                            HistoryTypeFilter.Image -> BrandyIcons.Image
                            HistoryTypeFilter.Video -> BrandyIcons.Video
                            HistoryTypeFilter.Audio -> BrandyIcons.Audio
                            HistoryTypeFilter.Pdf -> BrandyIcons.Pdf
                            HistoryTypeFilter.Text -> BrandyIcons.FileText
                            HistoryTypeFilter.Other -> BrandyIcons.File
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { typeName = option.name },
                            shape = CircleShape,
                            label = { Text(option.label) },
                            leadingIcon = if (icon != null) {
                                { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            ),
                        )
                    }
                }
            }
            if (filtered.isEmpty()) {
                item("emptyHistory") {
                    Column(
                        modifier = Modifier.fillMaxWidth().animateItem(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.height(12.dp))
                        AnimatedContent(status to fileType, label = "historyEmpty") { (st, ft) ->
                            val subtitle = when {
                                st == HistoryStatusFilter.Done -> "还没有已完成的传输记录"
                                st == HistoryStatusFilter.Failed -> "没有失败或中止的传输记录"
                                ft != HistoryTypeFilter.All -> "没有包含${ft.label}的传输记录"
                                else -> "发送或接收文件后会显示在这里"
                            }
                            EmptyView(title = "暂无匹配记录", subtitle = subtitle)
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { row ->
                    TaskCard(row, host, Modifier.animateItem(), onPreview, { cancelling = row.id })
                }
            }
        }
    }

    if (clearing) {
        ConfirmDialog(
            title = "清除记录",
            text = "将移除已完成和未完成的传输记录，不影响已保存的文件和正在传输的任务。",
            confirmLabel = "清除",
            onConfirm = {
                host.command("clear")
                clearing = false
            },
            onDismiss = { clearing = false },
            danger = true,
        )
    }
    cancelling?.let { id ->
        ConfirmDialog(
            title = "取消传输",
            text = "未完成的部分将被清理，已保存的文件会保留。",
            confirmLabel = "取消传输",
            onConfirm = {
                host.command("cancel", id)
                cancelling = null
            },
            onDismiss = { cancelling = null },
            danger = true,
        )
    }
}
