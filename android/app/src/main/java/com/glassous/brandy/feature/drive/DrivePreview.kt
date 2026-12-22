package com.glassous.brandy.feature.drive

import androidx.compose.runtime.Composable
import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.feature.preview.media.MediaQueueEntry
import com.glassous.brandy.ui.components.preview.UNIFIED_PDF_LIMIT
import com.glassous.brandy.ui.components.preview.UnifiedFilePreview
import com.glassous.brandy.ui.components.preview.UnifiedPreviewSource
import com.glassous.brandy.ui.components.preview.copyPreviewPdfBytes
import okhttp3.OkHttpClient
import java.io.InputStream
import java.io.OutputStream

internal const val PDF_LIMIT = UNIFIED_PDF_LIMIT

internal fun copyPreviewPdf(input: InputStream, output: OutputStream) = copyPreviewPdfBytes(input, output)

@Composable
internal fun DrivePreview(
    item: DiskItemDto,
    http: OkHttpClient,
    onClose: () -> Unit,
    onDownload: () -> Unit,
    onOpenWithDefaultApp: () -> Unit,
    onChromeVisibilityChanged: (Boolean) -> Unit = {},
    onMinimizeToFloat: (() -> Unit)? = null,
    mediaQueue: List<MediaQueueEntry>? = null,
) {
    UnifiedFilePreview(
        name = item.name,
        size = item.size,
        detail = driveMetadata(item),
        source = UnifiedPreviewSource.Remote(item.url, http),
        onClose = onClose,
        onPrimaryAction = onDownload,
        onOpenWithDefaultApp = onOpenWithDefaultApp,
        onChromeVisibilityChanged = onChromeVisibilityChanged,
        onMinimizeToFloat = onMinimizeToFloat,
        mediaQueue = mediaQueue,
    )
}
