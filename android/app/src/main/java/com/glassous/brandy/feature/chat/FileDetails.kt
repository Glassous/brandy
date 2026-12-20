package com.glassous.brandy.feature.chat

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import com.glassous.brandy.ui.icons.BrandyIcons
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glassous.brandy.ui.MessageFile
import com.glassous.brandy.ui.formatFileSize

@Composable
internal fun FileDetails(file: MessageFile, travel: Modifier, failed: Boolean) {
    val context = LocalContext.current
    Column(
        Modifier.safeDrawingPadding().padding(horizontal = 28.dp, vertical = 64.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(bundleFileIcon(file), null, travel.size(88.dp), tint = MaterialTheme.colorScheme.primary)
        Text(file.name.ifBlank { "未命名文件" }, style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        val type = file.name.substringAfterLast('.', "").takeIf { it.isNotBlank() }?.uppercase() ?: "文件"
        val size = formatFileSize(file.size)
        Text(if (size.isBlank()) type else "$type · $size", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(when {
            !file.downloadable -> "文件地址不可用"
            failed -> "预览加载失败，可下载后打开"
            else -> "暂不支持预览此格式"
        }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { download(context, file) }, enabled = file.downloadable) {
            Icon(BrandyIcons.Download, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("下载文件")
        }
    }
}

private fun download(context: Context, file: MessageFile) {
    val name = file.name.replace(Regex("[\\\\/\\u0000-\\u001F]"), "_")
        .trim().trim('.').ifBlank { "Brandy-文件" }
    val notice = try {
        val request = DownloadManager.Request(Uri.parse(file.url))
            .setTitle(name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        context.getSystemService(DownloadManager::class.java).enqueue(request)
        "已加入系统下载"
    } catch (_: Exception) {
        "无法开始下载，请检查文件地址或系统下载服务"
    }
    Toast.makeText(context, notice, Toast.LENGTH_SHORT).show()
}
