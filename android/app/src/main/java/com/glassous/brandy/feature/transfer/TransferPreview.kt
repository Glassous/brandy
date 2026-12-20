package com.glassous.brandy.feature.transfer

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.glassous.brandy.ui.components.SheetAction
import com.glassous.brandy.ui.components.preview.UnifiedFilePreview
import com.glassous.brandy.ui.components.preview.UnifiedPreviewSource
import com.glassous.brandy.ui.components.preview.UnifiedPreviewStage
import com.glassous.brandy.ui.components.previewType
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.formatTime
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.glescompose.sheet.FloatingBottomSheet
import com.glassous.glescompose.sheet.rememberFloatingBottomSheetState

internal fun TransferFile.previewType() = previewType(name)

@Composable
internal fun TransferFilePreviewScreen(
    file: TransferFile,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val uri = remember(file) { Uri.parse(file.source) }
    val type = remember(file.name) { file.previewType() }
    val stageBg = if (type.isVisualMedia) Color.Black else MaterialTheme.colorScheme.background
    var showActions by remember { mutableStateOf(false) }

    fun openExternal() {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "没有可打开此文件的应用", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareExternal() {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                setType("*/*")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "分享文件"))
        }.onFailure {
            Toast.makeText(context, "无法分享此文件", Toast.LENGTH_SHORT).show()
        }
    }

    UnifiedPreviewStage(
        backgroundColor = stageBg,
        onBack = onBack,
        capsuleActions = {
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = ::openExternal,
                modifier = Modifier.size(44.dp),
            ) {
                Icon(BrandyIcons.OpenInNew, contentDescription = "用其他应用打开", modifier = Modifier.size(20.dp))
            }
            IconButton(
                shapes = IconButtonDefaults.shapes(),
                onClick = { showActions = true },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(BrandyIcons.MoreVert, contentDescription = "文件详情与操作", modifier = Modifier.size(20.dp))
            }
        },
    ) {
        UnifiedFilePreview(
            name = file.name,
            size = file.size,
            detail = listOf(
                formatFileSize(file.size),
                if (file.modified > 0L) formatTime(file.modified) else "",
            ).filter { it.isNotBlank() }.joinToString(" · "),
            source = UnifiedPreviewSource.LocalUri(uri),
            onClose = onBack,
            onPrimaryAction = ::openExternal,
            primaryActionLabel = "用其他应用打开",
            primaryActionIcon = BrandyIcons.OpenInNew,
        )
    }

    if (showActions) {
        FloatingBottomSheet(
            onDismissRequest = { showActions = false },
            sheetState = rememberFloatingBottomSheetState(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = handleTopInset, bottom = 16.dp),
            ) {
                Text(file.name.ifBlank { "文件" }, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
                Text(
                    formatFileSize(file.size),
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SheetAction(BrandyIcons.OpenInNew, "用其他应用打开") {
                    showActions = false
                    openExternal()
                }
                SheetAction(BrandyIcons.Share, "分享给其他应用") {
                    showActions = false
                    shareExternal()
                }
            }
        }
    }
}
