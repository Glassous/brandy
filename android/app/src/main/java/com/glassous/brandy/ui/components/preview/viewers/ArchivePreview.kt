package com.glassous.brandy.ui.components.preview.viewers

import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.components.ZoomBox
import com.glassous.brandy.ui.components.codeLanguageFor
import com.glassous.brandy.ui.components.markdown.MarkdownCodeBlock
import com.glassous.brandy.ui.components.preview.previewGlyphFor
import com.glassous.brandy.ui.components.previewType
import com.glassous.brandy.ui.components.readTextPreview
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.icons.BrandyIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile

internal data class ArchiveEntryInfo(
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val compressedSize: Long,
)

internal data class ArchiveChildNode(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val size: Long,
    val compressedSize: Long,
    val childCount: Int = 0,
)

internal data class ApkSummary(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val iconBitmap: android.graphics.Bitmap?,
)

/**
 * 纯逻辑目录层筛选：给定平铺的压缩包条目与当前目录前缀（"" 或 "src/main/"），生成当前层级的文件夹与文件列表。
 */
internal fun listArchiveChildren(entries: List<ArchiveEntryInfo>, prefix: String): List<ArchiveChildNode> {
    val normPrefix = prefix.trim('/').let { if (it.isEmpty()) "" else "$it/" }
    val folders = linkedMapOf<String, Int>()
    val files = mutableListOf<ArchiveChildNode>()

    for (entry in entries) {
        val clean = entry.path.trimStart('/')
        if (clean.isEmpty() || !clean.startsWith(normPrefix)) continue
        val remainder = clean.removePrefix(normPrefix)
        if (remainder.isEmpty()) continue
        val slash = remainder.indexOf('/')
        if (slash >= 0) {
            val dirName = remainder.substring(0, slash)
            if (dirName.isNotEmpty()) {
                folders[dirName] = (folders[dirName] ?: 0) + if (entry.isDirectory) 0 else 1
            }
        } else if (!entry.isDirectory) {
            files.add(
                ArchiveChildNode(
                    name = remainder,
                    fullPath = clean,
                    isDirectory = false,
                    size = entry.size.coerceAtLeast(0L),
                    compressedSize = entry.compressedSize.coerceAtLeast(0L),
                ),
            )
        }
    }

    val folderNodes = folders.entries.map { (name, count) ->
        ArchiveChildNode(
            name = name,
            fullPath = "$normPrefix$name/",
            isDirectory = true,
            size = 0L,
            compressedSize = 0L,
            childCount = count,
        )
    }.sortedBy { it.name.lowercase() }

    return folderNodes + files.sortedBy { it.name.lowercase() }
}

/**
 * 读取 TAR 归档（支持普通 .tar 与 .tar.gz / .tgz）条目头列表。
 */
internal fun readTarEntries(input: InputStream): List<ArchiveEntryInfo> {
    val result = mutableListOf<ArchiveEntryInfo>()
    val header = ByteArray(512)
    while (true) {
        val read = readFully(input, header)
        if (read < 512) break
        if (header.all { it.toInt() == 0 }) break
        val name = header.copyOfRange(0, 100).takeWhile { it.toInt() != 0 }.toByteArray().decodeToString().trim()
        val prefix = header.copyOfRange(345, 500).takeWhile { it.toInt() != 0 }.toByteArray().decodeToString().trim()
        val fullPath = if (prefix.isNotEmpty()) "$prefix/$name" else name
        val sizeStr = header.copyOfRange(124, 136).takeWhile { it.toInt() != 0 }.toByteArray().decodeToString().trim()
        val size = sizeStr.toLongOrNull(8) ?: 0L
        val typeFlag = header[156].toInt().toChar()
        val isDir = typeFlag == '5' || fullPath.endsWith("/")
        if (fullPath.isNotEmpty()) {
            result.add(ArchiveEntryInfo(fullPath.trimEnd('/'), isDir, size, size))
        }
        val padded = ((size + 511L) / 512L) * 512L
        skipFully(input, padded)
    }
    return result
}

private fun readFully(input: InputStream, buf: ByteArray): Int {
    var total = 0
    while (total < buf.size) {
        val n = input.read(buf, total, buf.size - total)
        if (n == -1) break
        total += n
    }
    return total
}

private fun skipFully(input: InputStream, bytes: Long) {
    var remaining = bytes
    val skipBuf = ByteArray(4096)
    while (remaining > 0L) {
        val n = input.read(skipBuf, 0, minOf(skipBuf.size.toLong(), remaining).toInt())
        if (n == -1) break
        remaining -= n
    }
}

internal fun parseArchiveFile(file: File, fileName: String): List<ArchiveEntryInfo> {
    val lower = fileName.lowercase()
    return when {
        lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> {
            GZIPInputStream(BufferedInputStream(FileInputStream(file))).use(::readTarEntries)
        }
        lower.endsWith(".tar") -> {
            BufferedInputStream(FileInputStream(file)).use(::readTarEntries)
        }
        lower.endsWith(".gz") -> {
            val innerName = fileName.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { "payload" }
            listOf(ArchiveEntryInfo(innerName, false, file.length(), file.length()))
        }
        else -> {
            ZipFile(file).use { zip ->
                val list = mutableListOf<ArchiveEntryInfo>()
                val e = zip.entries()
                while (e.hasMoreElements()) {
                    val ze = e.nextElement()
                    list.add(
                        ArchiveEntryInfo(
                            path = ze.name.trimEnd('/'),
                            isDirectory = ze.isDirectory,
                            size = ze.size.coerceAtLeast(0L),
                            compressedSize = ze.compressedSize.coerceAtLeast(0L),
                        ),
                    )
                }
                list
            }
        }
    }
}

private sealed interface NestedArchivePreview {
    data class Text(val name: String, val content: String, val lang: String) : NestedArchivePreview
    data class Image(val name: String, val bitmap: android.graphics.Bitmap) : NestedArchivePreview
}

@Composable
internal fun ArchivePreviewViewer(
    file: File,
    fileName: String,
    topPadding: Dp,
    bottomPadding: Dp,
    onOpenWithDefaultApp: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isZipLike = remember(fileName) {
        val lower = fileName.lowercase()
        !lower.endsWith(".tar") && !lower.endsWith(".tar.gz") && !lower.endsWith(".tgz") && !lower.endsWith(".gz")
    }
    var entries by remember(file) { mutableStateOf<List<ArchiveEntryInfo>?>(null) }
    var apkInfo by remember(file) { mutableStateOf<ApkSummary?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    var currentPath by remember(file) { mutableStateOf("") }
    var nestedPreview by remember { mutableStateOf<NestedArchivePreview?>(null) }
    var nestedNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(file, fileName) {
        withContext(Dispatchers.IO) {
            runCatching { parseArchiveFile(file, fileName) }
                .onSuccess { entries = it }
                .onFailure { error = "无法解析此压缩包：${it.message ?: "格式损坏或受密码保护"}" }

            if (fileName.endsWith(".apk", ignoreCase = true)) {
                runCatching {
                    val pm = context.packageManager
                    val flags = PackageManager.GET_META_DATA
                    val pkg = if (Build.VERSION.SDK_INT >= 33) {
                        pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageArchiveInfo(file.absolutePath, flags)
                    }
                    if (pkg != null) {
                        val appInfo = pkg.applicationInfo?.apply {
                            sourceDir = file.absolutePath
                            publicSourceDir = file.absolutePath
                        }
                        val label = appInfo?.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg.packageName }
                        val icon = appInfo?.loadIcon(pm)?.toBitmap(128, 128)
                        apkInfo = ApkSummary(
                            appName = label,
                            packageName = pkg.packageName,
                            versionName = pkg.versionName.orEmpty(),
                            versionCode = pkg.longVersionCode,
                            minSdk = appInfo?.minSdkVersion ?: 0,
                            targetSdk = appInfo?.targetSdkVersion ?: 0,
                            iconBitmap = icon,
                        )
                    }
                }
            }
        }
    }

    val loaded = entries
    val colors = MaterialTheme.colorScheme
    when {
        error != null -> Box(modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
            Text(error.orEmpty(), color = colors.error, style = MaterialTheme.typography.bodyMedium)
        }
        loaded == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            LoadingIndicator()
        }
        else -> {
            val fileCount = remember(loaded) { loaded.count { !it.isDirectory } }
            val totalUncompressed = remember(loaded) { loaded.filter { !it.isDirectory }.sumOf { it.size } }
            val children = remember(loaded, currentPath) { listArchiveChildren(loaded, currentPath) }
            val crumbs = remember(currentPath) { currentPath.trim('/').split('/').filter { it.isNotBlank() } }

            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = topPadding,
                    bottom = bottomPadding + 24.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // APK 专属信息头卡
                apkInfo?.let { apk ->
                    item(key = "apkHeader") {
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = colors.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                if (apk.iconBitmap != null) {
                                    Image(
                                        bitmap = apk.iconBitmap.asImageBitmap(),
                                        contentDescription = apk.appName,
                                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)),
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(apk.appName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onPrimaryContainer)
                                    Text(apk.packageName, style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "v${apk.versionName} (${apk.versionCode}) · API ${apk.minSdk}→${apk.targetSdk}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onPrimaryContainer.copy(alpha = 0.78f),
                                    )
                                }
                                if (onOpenWithDefaultApp != null) {
                                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onOpenWithDefaultApp) {
                                        Text("安装")
                                    }
                                }
                            }
                        }
                    }
                }

                // 统计概要卡
                item(key = "archiveSummary") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(fileName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "$fileCount 个文件 · 压缩体积 ${formatFileSize(file.length())} · 解压后约 ${formatFileSize(totalUncompressed)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            // 面包屑导航
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "根目录",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (crumbs.isEmpty()) colors.primary else colors.onSurfaceVariant,
                                    fontWeight = if (crumbs.isEmpty()) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { currentPath = "" }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                                crumbs.forEachIndexed { idx, part ->
                                    Text("/", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                    val isLast = idx == crumbs.lastIndex
                                    Text(
                                        text = part,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isLast) colors.primary else colors.onSurfaceVariant,
                                        fontWeight = if (isLast) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                currentPath = crumbs.take(idx + 1).joinToString("/") + "/"
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                nestedNotice?.let { msg ->
                    item(key = "nestedNotice") {
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
                    }
                }

                if (crumbs.isNotEmpty()) {
                    item(key = "parentDir") {
                        Surface(
                            onClick = {
                                currentPath = crumbs.dropLast(1).let { if (it.isEmpty()) "" else it.joinToString("/") + "/" }
                            },
                            shape = MaterialTheme.shapes.medium,
                            color = colors.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(BrandyIcons.ArrowBack, null, Modifier.size(18.dp), tint = colors.primary)
                                Spacer(Modifier.width(10.dp))
                                Text("返回上一级", style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                            }
                        }
                    }
                }

                items(children, key = { it.fullPath }) { node ->
                    Surface(
                        onClick = {
                            nestedNotice = null
                            if (node.isDirectory) {
                                currentPath = node.fullPath
                            } else if (isZipLike) {
                                val innerType = previewType(node.name)
                                if (innerType == PreviewType.Image || innerType.isTextLike) {
                                    scope.launch(Dispatchers.IO) {
                                        runCatching {
                                            ZipFile(file).use { zip ->
                                                val ze = zip.getEntry(node.fullPath) ?: error("条目不存在")
                                                zip.getInputStream(ze).use { stream ->
                                                    if (innerType == PreviewType.Image) {
                                                        val bmp = BitmapFactory.decodeStream(stream) ?: error("无法解码图片")
                                                        NestedArchivePreview.Image(node.name, bmp)
                                                    } else {
                                                        val txt = readTextPreview(stream)
                                                        NestedArchivePreview.Text(node.name, txt, codeLanguageFor(node.name))
                                                    }
                                                }
                                            }
                                        }.onSuccess { preview ->
                                            withContext(Dispatchers.Main) { nestedPreview = preview }
                                        }.onFailure {
                                            withContext(Dispatchers.Main) { nestedNotice = "无法直接预览包内文件：${node.name}" }
                                        }
                                    }
                                } else {
                                    nestedNotice = "包内文件「${node.name}」暂不支持直接预览，可先用默认应用解压查看"
                                }
                            }
                        },
                        shape = MaterialTheme.shapes.medium,
                        color = colors.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (node.isDirectory) colors.secondaryContainer else colors.primaryContainer.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (node.isDirectory) BrandyIcons.FolderFilled else previewGlyphFor(node.name),
                                    contentDescription = null,
                                    tint = if (node.isDirectory) colors.onSecondaryContainer else colors.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(node.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = if (node.isDirectory) "${node.childCount} 项" else formatFileSize(node.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            if (node.isDirectory) {
                                Icon(BrandyIcons.ChevronRight, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    // 压缩包内文件二次预览弹层
    nestedPreview?.let { inner ->
        Dialog(
            onDismissRequest = { nestedPreview = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.surface,
                modifier = Modifier.fillMaxSize().padding(16.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when (inner) {
                                is NestedArchivePreview.Text -> inner.name
                                is NestedArchivePreview.Image -> inner.name
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { nestedPreview = null }) {
                            Icon(BrandyIcons.Close, contentDescription = "关闭")
                        }
                    }
                    when (inner) {
                        is NestedArchivePreview.Image -> ZoomBox(Modifier.fillMaxSize()) {
                            Image(
                                bitmap = inner.bitmap.asImageBitmap(),
                                contentDescription = inner.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        is NestedArchivePreview.Text -> SelectionContainer {
                            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
                                if (inner.lang.isNotBlank() && inner.lang != "txt") {
                                    MarkdownCodeBlock(code = inner.content, language = inner.lang, compact = false)
                                } else {
                                    Text(
                                        text = inner.content,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
