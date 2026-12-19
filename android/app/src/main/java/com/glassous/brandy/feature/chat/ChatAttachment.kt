package com.glassous.brandy.feature.chat

import android.net.Uri
import com.glassous.brandy.CosUpload
import com.glassous.brandy.data.model.DiskItemDto
import com.glassous.brandy.ui.inferFileType
import org.json.JSONObject

internal sealed interface ChatAttachmentSource {
    data class Local(val uri: Uri) : ChatAttachmentSource
    data class Cloud(val fileId: String, val url: String) : ChatAttachmentSource
}

internal data class ChatAttachment(
    val id: String,
    val name: String,
    val size: Long,
    val fileType: String,
    val source: ChatAttachmentSource,
    val uploaded: CosUpload.Uploaded? = null,
    val progress: Int? = null,
    val failure: String? = null,
) {
    val previewModel: Any
        get() = when (source) {
            is ChatAttachmentSource.Local -> source.uri
            is ChatAttachmentSource.Cloud -> source.url
        }

    fun messageFile(combined: Boolean): JSONObject = when (source) {
        is ChatAttachmentSource.Local -> {
            val file = checkNotNull(uploaded)
            JSONObject()
                .put("file_name", file.name)
                .put("file_size", file.size)
                .put("file_type", inferFileType(file.name, file.mime.substringBefore('/')))
                .put("url", file.url)
                .put("cos_key", file.key)
                .apply { if (!combined) put("type", "chat_file") }
        }
        is ChatAttachmentSource.Cloud -> JSONObject()
            .put("file_id", source.fileId)
            .put("file_name", name)
            .put("file_size", size)
            .put("url", source.url)
            .apply {
                if (combined) {
                    put("source", "cloud")
                    put("file_type", fileType)
                } else {
                    put("type", "file_share")
                }
            }
    }

    companion object {
        fun local(uri: Uri, file: CosUpload.LocalFile) = ChatAttachment(
            id = "local:$uri",
            name = file.name,
            size = file.size,
            fileType = inferFileType(file.name, file.mime.substringBefore('/')),
            source = ChatAttachmentSource.Local(uri),
        )

        fun cloud(item: DiskItemDto) = ChatAttachment(
            id = "cloud:${item.id}",
            name = item.name,
            size = item.size,
            fileType = inferFileType(item.name, ""),
            source = ChatAttachmentSource.Cloud(item.id, item.url),
        )
    }
}
