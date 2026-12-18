package com.glassous.brandy.ui

import com.google.gson.JsonParser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class MessageBody(
    val kind: String,
    val text: String,
    val title: String = "",
    val fileSize: Long = 0,
    val fileType: String = "",
    val url: String = "",
    val fileCount: Int = 0,
)

fun parseMessage(content: String): MessageBody {
    val trimmed = content.trim()
    if (trimmed.startsWith("{")) {
        val obj = runCatching { JsonParser.parseString(trimmed).asJsonObject }.getOrNull()
        if (obj != null) {
            val type = obj.get("type")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val name = obj.get("file_name")?.takeIf { !it.isJsonNull }?.asString
                ?: obj.get("name")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val size = obj.get("file_size")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
            val fileType = obj.get("file_type")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            val url = obj.get("url")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            when (type) {
                "chat_file" -> return MessageBody(
                    kind = if (fileType in setOf("image", "video", "audio")) fileType else "file",
                    text = when (fileType) { "image" -> "[图片]"; "video" -> "[视频]"; "audio" -> "[语音]"; else -> "[文件]" },
                    title = name.ifBlank { "文件" }, fileSize = size, fileType = fileType, url = url,
                )
                "file_share" -> return MessageBody("share", "[文件分享] " + name.ifBlank { "文件" }, name, size, url = url)
                "chat_bundle" -> {
                    val count = runCatching { obj.getAsJsonArray("files")?.size() ?: obj.getAsJsonArray("items")?.size() ?: 0 }.getOrDefault(0)
                    return MessageBody("bundle", "[文件合集]", "文件合集", fileCount = count)
                }
                "game_invite", "game_result", "game" -> return MessageBody("game", "[游戏] " + (obj.get("title")?.asString.orEmpty()), obj.get("title")?.asString.orEmpty())
            }
        }
    }
    return MessageBody("text", content)
}

fun previewOf(content: String, recalled: Boolean = false): String {
    if (recalled) return "消息已撤回"
    val parsed = parseMessage(content)
    return when (parsed.kind) {
        "share" -> parsed.text
        "bundle" -> if (parsed.fileCount > 0) "[文件合集] ${parsed.fileCount} 个文件" else "[文件合集]"
        "game" -> "[游戏]"
        else -> parsed.text.replace('\n', ' ').ifBlank { "[空消息]" }
    }
}

fun formatTime(epoch: Long): String {
    if (epoch <= 0) return ""
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(epoch).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), zone).format(DateTimeFormatter.ofPattern("HH:mm"))
    return when {
        date == today -> time
        date == today.minusDays(1) -> "昨天"
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("M月d日"))
        else -> date.format(DateTimeFormatter.ofPattern("yy/M/d"))
    }
}

fun formatMessageTime(epoch: Long): String {
    val zone = ZoneId.systemDefault()
    val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), zone)
    val date = dt.toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        date == today -> dt.format(DateTimeFormatter.ofPattern("HH:mm"))
        date == today.minusDays(1) -> "昨天 " + dt.format(DateTimeFormatter.ofPattern("HH:mm"))
        date.year == today.year -> dt.format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))
        else -> dt.format(DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm"))
    }
}

fun formatFullTime(epoch: Long): String =
    if (epoch <= 0) "" else LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch), ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

fun formatFileSize(size: Long): String {
    if (size <= 0) return ""
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = size.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) { value /= 1024; index++ }
    return if (index == 0) "$size B" else String.format(Locale.US, "%.1f %s", value, units[index])
}
