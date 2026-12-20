package com.glassous.brandy.feature.transfer

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import com.glassous.brandy.ui.icons.BrandyIcons
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.glassous.brandy.ui.components.DocumentPreview
import com.glassous.brandy.ui.components.PlayerPreview
import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.components.ZoomBox
import com.glassous.brandy.ui.components.previewType
import com.glassous.brandy.ui.components.readTextPreview
import com.glassous.brandy.ui.formatFileSize
import com.glassous.glescompose.dialog.LiquidGlassDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun TransferFile.previewType() = previewType(name)

@Composable
internal fun TransferPreview(file: TransferFile, dismiss: () -> Unit) {
    val uri = remember(file) { Uri.parse(file.source) }
    LiquidGlassDialog(onDismissRequest = dismiss) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(formatFileSize(file.size), style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = dismiss, shapes = IconButtonDefaults.shapes()) { Icon(BrandyIcons.Close, "关闭预览") }
        }
        key(file.source) {
            var failed by remember { mutableStateOf(uri.scheme != "content") }
            val fail = { failed = true }
            Column(Modifier.fillMaxWidth().padding(14.dp).heightIn(max = 480.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (failed) Text("文件已移动、权限已过期或格式不受支持。", Modifier.padding(20.dp))
                else when (file.previewType()) {
                    PreviewType.Image -> ZoomBox {
                        AsyncImage(model = uri, contentDescription = file.name, onError = { fail() }, modifier = Modifier.fillMaxSize())
                    }
                    PreviewType.Text -> TextPreview(uri, fail)
                    PreviewType.Pdf -> DocumentPreview(uri, fail)
                    PreviewType.Audio, PreviewType.Video -> PlayerPreview(uri, file.previewType() == PreviewType.Video, fail)
                    PreviewType.Other -> Text("暂不支持此格式的预览")
                }
            }
        }
    }
}

@Composable
private fun TextPreview(uri: Uri, fail: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(uri) {
        try {
            text = withContext(Dispatchers.IO) {
                checkNotNull(resolver.openInputStream(uri)).use(::readTextPreview)
            }
        } catch (_: Exception) { fail() }
    }
    if (text == null) CircularProgressIndicator()
    else SelectionContainer { Text(text.orEmpty(), Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) }
}
