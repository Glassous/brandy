package com.glassous.brandy.ui.components.preview

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glassous.brandy.ui.components.PreviewType
import com.glassous.brandy.ui.formatFileSize
import com.glassous.brandy.ui.icons.BrandyIcons
import com.glassous.brandy.ui.theme.LocalBrandyExtendedColors

internal const val DEFAULT_LARGE_FILE_THRESHOLD_MB = 20

/**
 * 统一阈值判定：远程文件大小超过设定阈值（默认 20 MB）且未在当前会话确认时，需先提示确认再开始加载/起播。
 */
internal fun shouldGateLargeFile(
    sizeBytes: Long,
    isRemote: Boolean,
    thresholdMb: Int,
): Boolean {
    if (!isRemote || thresholdMb <= 0 || sizeBytes <= 0L) return false
    val thresholdBytes = thresholdMb.toLong() * 1024L * 1024L
    return sizeBytes > thresholdBytes
}

private fun isMeteredNetwork(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    return runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
}

@Composable
internal fun LargeFileGateCard(
    name: String,
    size: Long,
    type: PreviewType,
    thresholdMb: Int,
    onContinuePreview: () -> Unit,
    onDownload: (() -> Unit)?,
    onOpenWithDefaultApp: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val metered = remember(context) { isMeteredNetwork(context) }
    val colors = MaterialTheme.colorScheme
    val extColors = LocalBrandyExtendedColors.current
    val badgeShape = MaterialShapes.Cookie7Sided.toShape()

    val loadHint = when (type) {
        PreviewType.Video -> "视频支持边播边缓冲，不会立即下载全量文件，但高码率播放仍会消耗较多流量。"
        PreviewType.Audio -> "音频将按播放进度流式加载，可在下方继续在线试听或直接下载保存。"
        PreviewType.Pdf, PreviewType.Docx, PreviewType.Xlsx, PreviewType.Pptx, PreviewType.Epub, PreviewType.Archive ->
            "该格式需先缓存完整文件后再解析渲染，耗时取决于当前网络速度。"
        else -> "该文件体积超过 $thresholdMb MB 预览提醒阈值，确认后将开始加载。"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 56.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = badgeShape,
                    color = if (metered) extColors.warningContainer else colors.primaryContainer,
                    modifier = Modifier.size(84.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = previewGlyphFor(name),
                            contentDescription = null,
                            tint = if (metered) extColors.onWarningContainer else colors.onPrimaryContainer,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Text(
                    text = "大文件预览确认",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = name.ifBlank { "未命名文件" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatFileSize(size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer,
                        modifier = Modifier
                            .background(colors.primaryContainer, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                    Text(
                        text = if (metered) "移动网络 · 消耗流量" else "Wi-Fi 网络",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (metered) extColors.onWarningContainer else extColors.onSuccessContainer,
                        modifier = Modifier
                            .background(
                                if (metered) extColors.warningContainer else extColors.successContainer,
                                CircleShape,
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = loadHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(22.dp))

                Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = onContinuePreview,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text("继续预览")
                }

                if (onDownload != null || onOpenWithDefaultApp != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (onDownload != null) {
                            FilledTonalButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = onDownload,
                                modifier = Modifier.weight(1f).height(44.dp),
                            ) {
                                Icon(BrandyIcons.Download, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("下载", maxLines = 1)
                            }
                        }
                        if (onOpenWithDefaultApp != null) {
                            OutlinedButton(
                                shapes = ButtonDefaults.shapes(),
                                onClick = onOpenWithDefaultApp,
                                modifier = Modifier.weight(1f).height(44.dp),
                            ) {
                                Icon(BrandyIcons.OpenInNew, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("默认应用", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
